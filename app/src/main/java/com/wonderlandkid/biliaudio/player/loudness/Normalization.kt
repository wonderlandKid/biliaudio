package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import android.os.BatteryManager
import com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

internal data class GainPlan(
    val key: Key, val measurement: Measurement?, val settings: Options,
    val collect: Boolean, val track: Measurement?, val fallback: Boolean,
)

internal data class OutputInfo(
    val song: Song, val source: String, val mode: Mode, val plan: GainPlan?,
    val applied: Double, val reason: String,
)

internal class Normalization(
    private val context: Context,
    private val scope: CoroutineScope,
    albums: AlbumRepository,
    private val waves: SeekVisualization,
) {
    private val prefs = context.getSharedPreferences("loudness", Context.MODE_PRIVATE)
    private val store = LoudnessStore(File(context.filesDir, "loudness"))
    @Volatile var buffering = false
    @Volatile var isPlaying = false
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val offline = OfflineAnalysis(context, waves, store) { shouldWait() }
    private val scanner = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "LoudnessScan")
    }.asCoroutineDispatcher()
    val options = MutableStateFlow(Options.read(prefs))
    private val catalog = AnalysisCatalog(store, waves, offline,
        { prefs.getString("last:${it.id}", null) },
        { song, quality -> prefs.edit().putString("last:${song.id}", quality).apply() })
    val scan = catalog.scan
    val rows = catalog.rows
    val output = MutableStateFlow<OutputInfo?>(null)
    val overrides = MutableStateFlow(0)
    private val request = MutableStateFlow(0L)
    @Volatile var playing: Key? = null
    val live = LiveAnalysis(scope, store, catalog::online)

    private fun shouldWait(): Boolean {
        val settings = options.value
        val reason = when {
            buffering -> "正在缓冲"
            settings.pausePlaying && isPlaying -> "等待播放暂停"
            settings.chargingOnly && !battery.isCharging -> "等待充电"
            else -> null
        }
        if (scan.value.waiting != reason) scan.update { it.copy(waiting = reason) }
        return reason != null
    }

    fun update(value: Options) {
        value.save(prefs)
        options.value = value
        Diag.log("Play", "normalization enabled=${value.enabled} target=${value.target}")
    }

    suspend fun albumMeasurement(keys: List<Key>): Measurement? = withContext(Dispatchers.IO) {
        val parts = keys.map { store.read(it) ?: return@withContext null }
        measure(parts)
    }

    fun overrideFor(key: String) = prefs.mode(key)
    fun setOverride(key: String, mode: Mode?) {
        prefs.edit().putString(key, mode?.name).apply()
        overrides.value++
    }

    fun start() {
        scope.launch(scanner) {
            catalog.resume(null)
            update(options.value.copy(enabled = true, auto = true))
            request.update { it + 1 }
        }
    }

    fun pause() = update(options.value.copy(auto = false))

    fun clear(song: Song? = null, restart: Boolean = false) {
        if (song == null && !restart) update(options.value.copy(auto = false, online = false))
        scope.launch(scanner) {
            if (restart || song == null) catalog.resume(song) else catalog.skip(song)
            if (song == null) store.clear() else store.remove(song)
            live.clear()
            if (restart) update(options.value.copy(enabled = true, auto = true))
            request.update { it + 1 }
            Diag.log("Play", "loudness clear song=${song?.id} restart=$restart")
        }
    }

    init {
        scope.launch(scanner) {
            val library = combine(albums.albums, albums.songs) { all, tracks ->
                val byAlbum = tracks.groupBy { it.album.id }
                all.flatMap { album ->
                    byAlbum[album.id]?.map { Song(album, it.track) } ?: listOf(Song(album,
                        Track(-album.id, "album:${album.id}", album.id, 0, album.title, 0, album.durationMs)))
                }.filter { it.duration in 1..86_400_000L }
            }.distinctUntilChanged()
            val policies = options.distinctUntilChangedBy { listOf(it.enabled, it.auto, it.local, it.cache) }
            combine(library, audioCacheChanges, policies, request) { songs, _, policy, _ ->
                songs to policy
            }.collectLatest { (songs, policy) ->
                delay(500)
                store.prune(songs.mapTo(mutableSetOf()) { it.album.id })
                catalog.scan(songs, policy, playing?.name)
            }
        }
    }

    inner class Queue(private val songs: List<Song>, contextKey: String) {
        private val settings = options.value
        private val mode = if (!settings.enabled) Mode.OFF else overrideFor(contextKey) ?: when {
            contextKey.startsWith("album:") -> settings.album
            contextKey.startsWith("playlist:") -> settings.playlist
            else -> settings.other
        }
        private val keys = mutableMapOf<Long, Key>()
        private var initialized = false
        private var common: Measurement? = null

        private fun quality(song: Song): String? {
            val last = prefs.getString("last:${song.id}", null)
            if (!song.album.isLocal && PlaybackSourcePreference.isOnlineFirst(context) && last != null) return last
            return waves.source(song.track, song.album)?.quality ?: last.takeUnless { song.album.isLocal }
        }

        // 在首次打开音源的加载线程冻结整组增益，播放过程中新增的统计不改变本轮响度。
        @Synchronized private fun group(song: Song, key: Key): Measurement? {
            if (!initialized) {
                initialized = true
                common = measure(songs.map { member ->
                    val k = if (member == song) key else member.key(quality(member) ?: return null)
                    keys[member.track.id] = k
                    store.read(k)?.takeIf { it.complete } ?: return null
                })
            }
            return common.takeIf { keys[song.track.id] == key }
        }

        inner class Ticket(val song: Song) {
            val strategy get() = mode
            @Volatile var source = "unknown"
                private set
            @Volatile var plan: GainPlan? = null
            fun snapshot(): GainPlan? {
                val current = plan ?: return null
                if ((mode != Mode.TRACK && !current.fallback) || current.measurement != null) return current
                val result = live.completed(current.key) ?: return current
                return current.copy(measurement = result, track = result, collect = false)
            }

            fun open(qualityId: Int?, online: Boolean) {
                source = when {
                    online -> "online"
                    song.album.isLocal -> "local"
                    else -> "cache"
                } + (qualityId?.let { "/$it" } ?: "")
                if (mode == Mode.OFF || song.duration !in 1..86_400_000L) return
                runCatching {
                    val version = qualityId?.toString() ?: quality(song) ?: return
                    val key = song.key(version)
                    if (plan?.key == key && plan?.measurement != null) return
                    prefs.edit().putString("last:${song.id}", version).apply()
                    val data = store.read(key)
                    val track = data?.let { measure(listOf(it)) }
                    val reference = if (mode == Mode.GROUP) group(song, key) else track
                    val fallback = mode == Mode.GROUP && reference == null && settings.fallbackTrack
                    val measured = if (fallback) track else reference
                    plan = GainPlan(key, measured, settings, online && data?.complete != true, track, fallback)
                }.onFailure {
                    plan = null
                    Diag.log("Play", "loudness lookup failed ${it.javaClass.simpleName}")
                }
            }
        }
        fun tickets() = songs.map { Ticket(it) }
    }
}

internal typealias Ticket = Normalization.Queue.Ticket
