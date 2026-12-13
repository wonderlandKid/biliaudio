package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import com.wonderlandkid.biliaudio.player.TrackTrim
import com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

internal data class ScanState(val total: Int = 0, val done: Int = 0, val scanning: Boolean = false)
internal data class GainPlan(val key: Key, val measurement: Measurement?, val target: Int, val collect: Boolean,
    val track: Measurement?)

internal class Normalization(
    private val context: Context,
    private val scope: CoroutineScope,
    albums: AlbumRepository,
    private val waves: SeekVisualization,
) {
    private val prefs = context.getSharedPreferences("loudness", Context.MODE_PRIVATE)
    private val store = LoudnessStore(File(context.filesDir, "loudness"))
    @Volatile var buffering = false
    private val offline = OfflineAnalysis(context, waves, store) { buffering }
    private val scanner = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "LoudnessScan")
    }.asCoroutineDispatcher()
    val options = MutableStateFlow(Options.read(prefs))
    val scan = MutableStateFlow(ScanState())
    val now = MutableStateFlow("尚未分析")
    private val request = MutableStateFlow(0L)
    private val ready = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile var playing: Key? = null
    val live = LiveAnalysis(scope, store) { key, percent ->
        if (percent == 100) {
            val prefix = key.name.substringBeforeLast('-') + "-"
            if (ready.add(prefix)) scan.update { it.copy(done = ready.size.coerceAtMost(it.total)) }
        }
        if (playing == key) now.value = if (percent == 100) "已分析，下次播放生效" else "响度分析中 · $percent%"
    }

    fun update(value: Options) {
        value.save(prefs)
        options.value = value
        Diag.log("Play", "normalization enabled=${value.enabled} target=${value.target}")
    }

    fun overrideFor(key: String) = prefs.mode(key)
    fun setOverride(key: String, mode: Mode?) {
        prefs.edit().putString(key, mode?.name).apply()
    }

    fun start() {
        update(options.value.copy(enabled = true, auto = true))
        request.value++
    }

    fun pause() = update(options.value.copy(auto = false))

    fun clear() {
        update(options.value.copy(auto = false, online = false))
        scope.launch(Dispatchers.IO) {
            store.clear()
            live.clear()
            ready.clear()
            scan.update { it.copy(done = 0, scanning = false) }
            Diag.log("Play", "loudness cache cleared")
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
            }.distinctUntilChangedBy { songs -> songs.map { listOf(it.track, it.page.cid, it.page.bvid) } }
            combine(library, audioCacheChanges, options.map { it.enabled && it.auto }.distinctUntilChanged(), request) {
                songs, _, enabled, _ -> songs to enabled
            }.collectLatest { (songs, enabled) ->
                delay(500)
                val epoch = store.generation
                store.prune(songs.mapTo(mutableSetOf()) { it.album.id })
                ready.clear()
                for (song in songs) {
                    currentCoroutineContext().ensureActive()
                    val last = prefs.getString("last:${song.id}", null) ?: continue
                    if (store.read(song.key(last))?.complete == true) ready.add(song.id)
                }
                scan.value = ScanState(songs.size, ready.size, enabled)
                if (enabled) try {
                    Diag.log("Play", "loudness scan start count=${songs.size}")
                    val current = playing?.name
                    offline.run(songs.sortedByDescending { current?.startsWith(it.id) == true }, epoch) { song, version ->
                        if (store.generation != epoch) return@run
                        val lastKey = "last:${song.id}"
                        if (prefs.getString(lastKey, null) != version) prefs.edit().putString(lastKey, version).apply()
                        ready.add(song.id)
                        scan.update { it.copy(done = ready.size.coerceAtMost(it.total)) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Diag.log("Play", "loudness scan error ${e.javaClass.simpleName}")
                } finally {
                    scan.update { it.copy(scanning = false) }
                    Diag.log("Play", "loudness scan stopped count=${ready.size}")
                }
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
            val modeName get() = mode.name
            @Volatile var source = "unknown"
                private set
            val uid = song.track.uid.ifBlank { "album:${song.album.id}" }
            @Volatile var trim = TrackTrim.preferences(context).getInt(uid, 0)
            @Volatile var plan: GainPlan? = null
            fun snapshot(): GainPlan? {
                val current = plan ?: return null
                if (mode != Mode.TRACK || current.measurement != null) return current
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
                    val measured = if (mode == Mode.GROUP) group(song, key) else track
                    plan = GainPlan(key, measured, settings.target, online && data?.complete != true, track)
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
