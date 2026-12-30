package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

// 只在分曲边界拆分，单曲不截断。较长的整轨可以提前保存已完成的分曲。
internal fun <T> splitTracks(sorted: List<T>, startMs: (T) -> Long): List<List<T>> {
    val groups = mutableListOf<List<T>>()
    var first = 0
    for (i in 1 until sorted.size) {
        if (startMs(sorted[i]) - startMs(sorted[first]) >= 300_000L) {
            groups.add(sorted.subList(first, i))
            first = i
        }
    }
    if (first < sorted.size) groups.add(sorted.subList(first, sorted.size))
    return groups
}

// 调度和提交始终回到同一条扫描线程。任一解码失败后先排空在途任务，再串行重试。
internal suspend fun <T : Any> rollingScan(width: Int, next: () -> T?, process: suspend (Int, T) -> Boolean) {
    if (width == 1) {
        next()?.let { process(0, it) }
        return
    }
    coroutineScope {
        var drain = false
        repeat(width) { slot ->
            launch {
                while (!drain) {
                    ensureActive()
                    val task = next() ?: break
                    if (!process(slot, task)) drain = true
                }
            }
        }
    }
}

internal data class ScanPriority(
    val playing: String?,
    val queue: Map<String, Int>,
    val recent: Map<Long, Int>,
) {
    fun rank(id: String, album: Long): Int {
        if (playing?.startsWith(id) == true) return -1
        return queue[id] ?: recent[album]?.let { queue.size + it } ?: Int.MAX_VALUE
    }
}

internal data class AnalysisRow(
    val song: Song,
    val source: SeekVisualization.Source?,
    val key: Key?,
    val quality: String?,
    val percent: Int,
    val measurement: Measurement?,
    val failed: Boolean = false,
) {
    val complete get() = percent == 100
    fun eligible(options: Options) = source != null && if (song.album.isLocal) options.local else options.cache
}

internal data class ScanState(
    val total: Int = 0,
    val done: Int = 0,
    val scanning: Boolean = false,
    val cancelled: Boolean = false,
    val filePercent: Int? = null,
    val current: String? = null,
    val waiting: String? = null,
    val failed: Int = 0,
    val minutes: Int? = null,
    val bytes: Long = 0L,
)

internal fun filePercent(positionUs: Long, lengthUs: Long): Int =
    (positionUs.coerceIn(0, lengthUs) * 100 / lengthUs).toInt().coerceAtMost(99)

internal fun Options.shouldScan(manual: Boolean) = (manual || (enabled && auto)) && (local || cache)

internal fun coverage(data: Slices?): Int = when {
    data == null -> 0
    data.complete -> 100
    else -> (data.power.count { it.isFinite() } * 100L / data.power.size).toInt().coerceAtMost(99)
}

// 最近播放和次数每次切歌都会更新，不应让 collectLatest 取消正在解码的任务。
internal fun analysisSongs(albums: List<Album>, tracks: List<TrackWithAlbum>): List<Song> {
    val byAlbum = tracks.groupBy { it.album.id }
    return albums.flatMap { original ->
        val album = original.copy(lastPlayedAt = null, playCount = 0)
        byAlbum[album.id]?.map { Song(album, it.track) } ?: listOf(Song(album, album.wholeAlbumTrack()))
    }.filter { it.duration in 1..86_400_000L }
}

// 只在文件切换时发布汇总，资料库不持有逐帧能量数组。
internal class AnalysisCatalog(
    private val store: LoudnessStore,
    private val waves: SeekVisualization,
    private val decoder: OfflineAnalysis,
    private val lastQuality: (Song) -> String?,
    private val rememberQuality: (Song, String) -> Unit,
) {
    private val skipped = mutableSetOf<String>()
    fun skip(song: Song) { skipped.add(song.id) }
    fun resume(song: Song?) {
        if (song == null) skipped.clear() else skipped.remove(song.id)
    }

    val rows = MutableStateFlow<List<AnalysisRow>>(emptyList())
    val scan = MutableStateFlow(ScanState())

    private fun read(song: Song, sources: SeekVisualization.Sources): AnalysisRow {
        val source = runCatching { sources.source(song.track, song.album) }.getOrNull()
        val quality = source?.quality ?: lastQuality(song).takeUnless { song.album.isLocal }
        val key = quality?.let(song::key)
        val data = key?.let(store::read)
        return AnalysisRow(song, source, key, quality, coverage(data), data?.let { measure(listOf(it)) },
            failed = song.album.isLocal && source == null)
    }

    fun online(key: Key, percent: Int) {
        val result = if (percent == 100) store.read(key)?.let { measure(listOf(it)) } else null
        rows.update { list ->
            list.map { row ->
                if (row.key == key || (row.source == null && key.name.startsWith(row.song.id))) {
                    row.copy(key = key, percent = percent, measurement = result, failed = false)
                } else row
            }
        }
    }

    suspend fun scan(songs: List<Song>, settings: Options, manual: Boolean, priority: () -> ScanPriority, ready: () -> Unit) {
        val epoch = store.generation
        val revision = audioCacheChanges.value
        val enabled = settings.shouldScan(manual)
        val sources = waves.Sources()
        val all = songs.mapIndexed { index, song ->
            if (index % 16 == 0) yield()
            read(song, sources)
        }
        rows.value = all
        val available = all.filter { it.eligible(settings) && it.song.id !in skipped }
        val missing = available.filterNot { it.complete }
        scan.value = ScanState(available.size, available.size - missing.size, enabled && missing.isNotEmpty(),
            bytes = store.bytes())
        ready()
        if (!enabled || missing.isEmpty()) return
        Diag.log("Play", "loudness scan start manual=$manual count=${missing.size}")
        val tasks = missing.groupBy { it.source!!.uri }.values.flatMap { file ->
            val sorted = file.sortedBy { it.song.start }
            if (manual) splitTracks(sorted) { it.song.start } else listOf(sorted)
        }.toMutableList()
        val lanes = when {
            !manual -> 1
            Runtime.getRuntime().availableProcessors() >= 8 -> 3
            Runtime.getRuntime().availableProcessors() >= 4 -> 2
            else -> 1
        }
        val started = System.nanoTime()
        val total = missing.sumOf { it.song.duration }
        val active = arrayOfNulls<String>(lanes)
        val processed = LongArray(lanes)
        var previous: ScanPriority? = null
        fun next(): List<AnalysisRow>? {
            if (tasks.isEmpty() || store.generation != epoch) return null
            val order = priority()
            if (order != previous) {
                tasks.sortBy { file -> file.minOf { order.rank(it.song.id, it.song.album.id) } }
                previous = order
            }
            return tasks.removeAt(0)
        }

        suspend fun runTasks(width: Int) {
            decoder.awaitCapacity()
            scan.update { it.copy(waiting = "等待波形解码完成") }
            waves.decoder.withLock {
                scan.update { it.copy(waiting = null) }
                rollingScan(width, ::next) { slot, file ->
                    val album = file.first().song.album
                    val ms = file.sumOf { it.song.duration }
                    active[slot] = album.title
                    fun showActive() {
                        scan.update { it.copy(current = active.filterNotNull().distinct().joinToString(" · ")) }
                    }
                    showActive()
                    val base = processed[slot]
                    val start = System.nanoTime()
                    var last = -1
                    val success = analyze(file, epoch, revision, width > 1) { percent ->
                        if (percent != last) {
                            last = percent
                            synchronized(processed) {
                                processed[slot] = base + ms * percent / 100
                                val done = processed.sum()
                                val elapsedMs = (System.nanoTime() - started) / 1_000_000
                                val estimate = if (done == 0L) null else
                                    (elapsedMs.toDouble() / done * (total - done) / 60000).roundToInt().coerceAtLeast(1)
                                scan.update { it.copy(filePercent = (done * 100 / total).toInt(), minutes = estimate) }
                            }
                        }
                    }
                    active[slot] = null
                    showActive()
                    if (manual) Diag.log("Play", "loudness task slot=$slot album=${album.id} tracks=${file.size} " +
                        "audioMs=$ms elapsedMs=${(System.nanoTime() - start) / 1_000_000} success=$success")
                    if (!success && width > 1) {
                        synchronized(processed) { processed[slot] = base }
                        tasks.add(0, file)
                        false
                    } else {
                        if (store.generation == epoch) publish(file)
                        true
                    }
                }
            }
        }

        try {
            if (manual && lanes > 1) runTasks(lanes)
            if (manual && tasks.isNotEmpty() && lanes > 1) Diag.log("Play", "loudness retry serial")
            while (tasks.isNotEmpty() && store.generation == epoch) {
                runTasks(1)
                if (!manual) delay(100)
            }
        } finally {
            scan.update { it.copy(scanning = false, current = null, filePercent = null, waiting = null, minutes = null, bytes = store.bytes()) }
            Diag.log("Play", "loudness scan stopped done=${scan.value.done} failed=${scan.value.failed}")
        }
    }

    private suspend fun analyze(file: List<AnalysisRow>, epoch: Long, revision: Long, parallel: Boolean, progress: (Int) -> Unit): Boolean {
        val parts = file.sortedBy { it.song.start }.map { it.song to it.source!! }
        return try {
            decoder.decodeFile(parts, epoch, parallel, progress, revision) { song, quality ->
                if (epoch == store.generation) rememberQuality(song, quality)
            }
            progress(100)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diag.log("Play", "loudness scan failed album=${file.first().song.album.id} type=${e.javaClass.simpleName}")
            false
        }
    }

    private fun publish(file: List<AnalysisRow>) {
        val changes = file.associate { row ->
            val data = store.read(row.key!!)
            row.song.id to row.copy(percent = coverage(data), measurement = data?.let { measure(listOf(it)) },
                failed = data?.complete != true)
        }
        rows.update { list -> list.map { changes[it.song.id] ?: it } }
        val complete = changes.values.count { it.complete }
        if (complete != changes.size) {
            Diag.log("Play", "loudness incomplete album=${file.first().song.album.id} complete=$complete/${changes.size}")
        }
        scan.update { it.copy(done = it.done + complete, failed = it.failed + changes.size - complete) }
    }
}
