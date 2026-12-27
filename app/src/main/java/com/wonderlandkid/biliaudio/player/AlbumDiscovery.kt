package com.wonderlandkid.biliaudio.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.wonderlandkid.biliaudio.data.impl.AudioCacheLogic
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.Calendar
import kotlin.random.Random

data class AlbumPick(val album: Album, val reason: String)

internal const val DAY_MS = 86_400_000L
private fun Album.recent(now: Long) = lastPlayedAt?.let { now - it < 3 * DAY_MS } == true
private fun Album.artistKey() = artist.trim().lowercase()

/** 仅在换批、跨日或准备接力时读取统计快照。 */
internal class AlbumPool(
    val albums: List<Album>,
    private val listened: Map<Long, Long>,
    private val now: Long,
) {
    private fun time(a: Album) = listened[a.id] ?: 0L
    private val artists = albums.groupBy { it.artistKey() }.mapValues { (_, records) ->
        records.sumOf { time(it) * (if (it.recent(now)) 2.0 else 1.0) }
    }
    private fun affinity(a: Album) = if (a.artist.isBlank()) 0.0 else artists.getValue(a.artistKey())

    fun daily(previous: Set<Long>): List<AlbumPick> = buildList {
        val remaining = albums.shuffled().toMutableList()
        fun pick(reason: String, score: (Album) -> Double) {
            val a = remaining.maxWithOrNull(compareBy<Album>(
                { it.id !in previous }, { !it.recent(now) },
                { candidate -> none { it.album.artistKey() == candidate.artistKey() } }, score,
            )) ?: return
            remaining.remove(a)
            val label = when {
                time(a) == 0L -> "尚无收听记录"
                reason == "久违重逢" && !a.recent(now) && a.lastPlayedAt != null ->
                    "已有 ${(now - a.lastPlayedAt) / DAY_MS} 天没听了"
                reason == "今日偏爱" && affinity(a) > time(a) -> "常听艺术家的专辑"
                else -> "今日精选"
            }
            add(AlbumPick(a, label))
        }
        pick("久违重逢") { if (it.lastPlayedAt == null) 0.0 else time(it).toDouble() }
        pick("遗珠发现") { -time(it).toDouble() / it.durationMs.coerceAtLeast(1) }
        pick("今日偏爱") { affinity(it) }
    }

    fun next(current: Album, settings: RelaySettings, exclude: Set<Long>, avoid: Long?): Album? {
        if (settings.mode == RelayMode.OFF) return null
        val candidates = albums.filter {
            it.id != current.id && it.id !in exclude &&
                (!settings.avoidRecent || !it.recent(now)) &&
                (settings.mode != RelayMode.ARTIST ||
                    (current.artist.isNotBlank() && it.artistKey() == current.artistKey()))
        }
        val pool = candidates.filterNot { it.id == avoid }.ifEmpty { candidates }
        if (settings.mode != RelayMode.SMART) return pool.randomOrNull()
        val maxArtist = artists.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val maxTime = listened.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        return pool.maxByOrNull {
            val days = it.lastPlayedAt?.let { last -> (now - last).coerceAtLeast(0) / DAY_MS } ?: 30L
            30 * affinity(it) / maxArtist + 25.0 * time(it) / maxTime +
                25.0 * days.coerceAtMost(30) / 30 + (if (time(it) == 0L) 10 else 0) + Random.nextDouble(10.0)
        }
    }
}

class AlbumDiscovery internal constructor(
    context: Context,
    private val library: AlbumRepository,
    private val stats: PlaybackStatsRepository,
    private val cache: AudioCacheRepository,
) {
    private val prefs = context.getSharedPreferences("album_picks", Context.MODE_PRIVATE)
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val batch = MutableStateFlow(prefs.getInt("batch", 0))
    fun refresh() = batch.update { it + 1 }

    internal suspend fun album(id: Long) = library.getAlbum(id)

    internal fun offline() = network?.getNetworkCapabilities(network.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true

    internal suspend fun pool(offlineOnly: Boolean, input: List<Album>? = null) = withContext(Dispatchers.IO) {
        val all = input ?: library.albums.first()
        val available = if (!offlineOnly) all else {
            val tracks = library.songs.first().groupBy({ it.album.id }, { it.track })
            all.filter { a ->
                a.isLocal || AudioCacheLogic.targetPages(a.cid, a.page, tracks[a.id].orEmpty()).let { pages ->
                    pages.isNotEmpty() && pages.all { cache.getCached(a.copy(cid = it.cid, page = it.page)) != null }
                }
            }
        }
        val times = stats.observeAlbumListening(Int.MAX_VALUE).first().associate { it.albumId to it.listenedMs }
        AlbumPool(available, times, System.currentTimeMillis())
    }

    private val dates = flow {
        while (true) {
            val date = Calendar.getInstance()
            emit("${date.get(Calendar.YEAR)}-${date.get(Calendar.DAY_OF_YEAR)}" to offline())
            delay(60_000)
        }
    }.distinctUntilChanged()

    val daily = combine(library.albums, dates, batch) { albums, date, tick ->
        val byId = albums.associateBy { it.id }
        val (day, offline) = date
        val key = "$day/$tick/$offline"
        val saved = prefs.getString("picks", "").orEmpty().split('|').mapNotNull { entry ->
            val album = byId[entry.substringBefore(':').toLongOrNull()] ?: return@mapNotNull null
            AlbumPick(album, entry.substringAfter(':'))
        }
        if (prefs.getString("day", null) == key && saved.size == minOf(3, albums.size)) saved
        else {
            val pool = pool(offline, albums)
            val fresh = pool.daily(saved.mapTo(hashSetOf()) { it.album.id })
            val picks = if (fresh.size > 1 && fresh == saved) fresh.drop(1) + fresh.first() else fresh
            prefs.edit().putInt("batch", tick).putString("day", key)
                .putString("picks", picks.joinToString("|") { "${it.album.id}:${it.reason}" }).apply()
            picks
        }
    }.flowOn(Dispatchers.IO)
}
