package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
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

internal enum class ManualScan { Idle, Preparing, Running, Finished }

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
    private val power = context.getSystemService(PowerManager::class.java)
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
    private data class ScanRequest(val revision: Long = 0, val manual: Boolean = false, val cancel: Boolean = false)
    val manualScan = MutableStateFlow(ManualScan.Idle)
    @Volatile private var foreground = false
    private val request = MutableStateFlow(ScanRequest())
    private var manualCacheRevision = 0L
    @Volatile private var queued = emptyMap<String, Int>()
    private val recent = albums.recentAlbums.map { albums ->
        albums.map { it.id }.withIndex().associate { it.value to it.index }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    @Volatile var playing: Key? = null
    val live = LiveAnalysis(scope, store, catalog::online)

    private fun shouldWait(): Boolean {
        val settings = options.value
        val reason = when {
            Build.VERSION.SDK_INT >= 29 && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> "等待设备降温"
            foreground -> null
            buffering -> "正在缓冲"
            settings.pausePlaying && isPlaying -> "等待播放暂停"
            settings.chargingOnly && !battery.isCharging -> "等待充电"
            else -> null
        }
        if (scan.value.waiting != reason) {
            Diag.log("Play", "loudness wait=${reason ?: "resume"}")
            scan.update { it.copy(waiting = reason) }
        }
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

    fun scanOnce() {
        if (!manualScan.compareAndSet(ManualScan.Idle, ManualScan.Preparing)) return
        try {
            ContextCompat.startForegroundService(context, Intent(context, ManualScanService::class.java))
        } catch (e: RuntimeException) {
            scanUnavailable(e)
            return
        }
    }

    fun scanUnavailable(error: RuntimeException) {
        Diag.log("Play", "loudness service unavailable type=${error.javaClass.simpleName}")
        closeManualScan()
        android.widget.Toast.makeText(context, "无法启动响度分析，请稍后重试", android.widget.Toast.LENGTH_LONG).show()
    }

    fun beginPreparedScan() {
        if (manualScan.value != ManualScan.Preparing) return
        manualCacheRevision = audioCacheChanges.value
        request.update { ScanRequest(it.revision + 1, manual = true) }
        Diag.log("Play", "loudness manual scan requested")
    }

    fun closeManualScan() {
        val state = manualScan.getAndUpdate { ManualScan.Idle }
        if (state == ManualScan.Idle) return
        val changed = manualCacheRevision != audioCacheChanges.value
        val cancelled = state != ManualScan.Finished
        if (changed || cancelled) {
            request.update { ScanRequest(it.revision + 1, cancel = !changed) }
            Diag.log("Play", "loudness manual close cancelled=$cancelled cacheChanged=$changed")
        }
    }

    fun pause() {
        request.update { ScanRequest(it.revision + 1) }
        if (options.value.auto) update(options.value.copy(auto = false))
    }

    fun clear(song: Song? = null, restart: Boolean = false) {
        if (song == null && !restart) {
            request.update { ScanRequest(it.revision + 1) }
            update(options.value.copy(auto = false, online = false))
        }
        scope.launch(scanner) {
            if (restart || song == null) catalog.resume(song) else catalog.skip(song)
            if (song == null) store.clear() else store.remove(song)
            live.clear()
            if (restart) update(options.value.copy(enabled = true, auto = true))
            request.update { ScanRequest(it.revision + 1) }
            Diag.log("Play", "loudness clear song=${song?.id} restart=$restart")
        }
    }

    init {
        scope.launch(scanner) {
            val library = combine(albums.albums, albums.songs, ::analysisSongs).distinctUntilChanged()
            val policies = options.distinctUntilChangedBy { listOf(it.enabled, it.auto, it.local, it.cache) }
            var consumed = -1L
            combine(library, audioCacheChanges, policies, request) { songs, _, policy, trigger ->
                Triple(songs, policy, trigger)
            }.distinctUntilChanged { old, new ->
                // 手动分析固定本轮文件清单，缓存变动不打断正在解码的整轨。
                old.third == new.third && new.third.manual && new.third.revision != consumed
            }.collectLatest { (songs, policy, trigger) ->
                if (trigger.cancel && trigger.revision != consumed) {
                    consumed = trigger.revision
                    scan.update { it.copy(cancelled = true, waiting = null) }
                    return@collectLatest
                }
                val manual = trigger.manual && trigger.revision != consumed
                if (manual) {
                    if (trigger != request.value || manualScan.value != ManualScan.Preparing) return@collectLatest
                    catalog.resume(null)
                    foreground = true
                } else delay(500)
                try {
                    store.prune(songs.mapTo(mutableSetOf()) { it.album.id })
                    catalog.scan(songs, policy, manual, { ScanPriority(playing?.name, queued, recent.value) }) {
                        if (manual && request.value == trigger) {
                            manualScan.compareAndSet(ManualScan.Preparing, ManualScan.Running)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Diag.log("Play", "loudness scan error type=${e.javaClass.simpleName}")
                    scan.update { it.copy(scanning = false, waiting = "扫描异常，请重试") }
                } finally {
                    foreground = false
                }
                if (manual && request.value == trigger) {
                    consumed = trigger.revision
                    manualScan.update { if (it == ManualScan.Idle) it else ManualScan.Finished }
                }
            }
        }
    }

    fun plans(songs: List<Song>, contextKey: String, albumOrder: Map<Long, List<String>>): List<Ticket> {
        queued = songs.withIndex().associate { it.value.id to it.index }
        val settings = options.value
        val sections = settings.sections(songs, contextKey, albumOrder, ::overrideFor)
        Diag.log("Loudness", "plan source=${contextKey.substringBefore(':')} tracks=${songs.size} " +
            "groups=${sections.count { it.mode == Mode.GROUP }}")
        return sections.flatMap { (members, mode) -> Queue(members, mode, settings).tickets() }
    }

    inner class Queue(private val songs: List<Song>, private val mode: Mode, private val settings: Options) {
        private val group = GroupLoudness(songs, store)

        private fun quality(song: Song, sources: SeekVisualization.Sources = waves.Sources()): String? {
            val last = prefs.getString("last:${song.id}", null)
            if (!song.album.isLocal && PlaybackSourcePreference.isOnlineFirst(context) && last != null) return last
            return sources.source(song.track, song.album)?.quality ?: last.takeUnless { song.album.isLocal }
        }

        inner class Ticket(val song: Song) {
            // 编辑保留当前 MediaItem 和正在输出的增益，下一次加载才使用重算后的票据。
            @Volatile var replay: Ticket? = null
            fun forStream() = replay?.takeIf { it.source != "unknown" } ?: this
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
                    if (mode == Mode.TRACK && plan?.key == key && plan?.measurement != null) return
                    prefs.edit().putString("last:${song.id}", version).apply()
                    val data = store.read(key)
                    val track = data?.let { measure(listOf(it)) }
                    val reference = if (mode == Mode.GROUP) {
                        val sources = waves.Sources()
                        group.resolve(song, key, data, audioCacheChanges.value) { member ->
                            // 同一分 P 的切片必须全部使用本次实际打开的音质。
                            if (!song.album.isLocal && member.album.id == song.album.id && member.page.cid == song.page.cid)
                                member.key(version)
                            else quality(member, sources)?.let(member::key)
                        }
                    } else track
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

// 只在打开音源时核对。已输出的增益由 GainSink 保持，下一首可使用补齐的测量。
internal class GroupLoudness(private val songs: List<Song>, private val store: LoudnessStore) {
    private val keys = mutableMapOf<Song, Key>()
    private var revision = -1L
    private var generation = -1L
    private var common: Measurement? = null

    @Synchronized fun resolve(
        song: Song, key: Key, data: Slices?, cacheRevision: Long, lookup: (Song) -> Key?,
    ): Measurement? {
        if (revision == cacheRevision && generation == store.generation && keys[song] == key) {
            common?.let { return it }
        }
        common = null
        keys.clear()
        if (data?.complete != true) return null
        revision = cacheRevision
        generation = store.generation
        keys[song] = key
        // 重复歌曲参与多次计权，原始切片只读一次。
        val parts = mutableMapOf(song to data)
        common = measure(songs.map { member ->
            parts.getOrPut(member) {
                val memberKey = lookup(member) ?: return null
                keys[member] = memberKey
                store.read(memberKey)?.takeIf { it.complete } ?: return null
            }
        })
        return common
    }
}
