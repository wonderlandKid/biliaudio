package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.roundToInt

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

    private fun read(song: Song): AnalysisRow {
        val source = runCatching { waves.source(song.track, song.album) }.getOrNull()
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

    suspend fun scan(songs: List<Song>, settings: Options, priority: String?, manual: Boolean, ready: () -> Unit) {
        val epoch = store.generation
        val enabled = settings.shouldScan(manual)
        val all = songs.mapIndexed { index, song ->
            if (index % 16 == 0) yield()
            read(song)
        }
        rows.value = all
        val available = all.filter { it.eligible(settings) && it.song.id !in skipped }
        val missing = available.filterNot { it.complete }.sortedByDescending { priority?.startsWith(it.song.id) == true }
        scan.value = ScanState(available.size, available.size - missing.size, enabled && missing.isNotEmpty(),
            failed = all.count { settings.local && it.failed }, bytes = store.bytes())
        ready()
        if (!enabled || missing.isEmpty()) return
        Diag.log("Play", "loudness scan start manual=$manual count=${missing.size}")
        var remaining = missing.sumOf { it.song.duration }
        var duration = 0L
        var elapsed = 0L
        try {
            for (file in missing.groupBy { it.source!!.uri }.values) {
                currentCoroutineContext().ensureActive()
                if (store.generation != epoch) return
                val parts = file.sortedBy { it.song.start }.map { it.song to it.source!! }
                scan.update { it.copy(current = parts.first().first.album.title, filePercent = null, waiting = null) }
                val start = System.nanoTime()
                try {
                    decoder.decodeFile(parts, epoch, waitingForDecoder = { waiting ->
                        scan.update { it.copy(waiting = if (waiting) "等待波形解码完成" else null) }
                    }, progress = { percent ->
                        if (scan.value.filePercent != percent) scan.update { it.copy(filePercent = percent) }
                    }) { song, quality ->
                        if (epoch == store.generation) rememberQuality(song, quality)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Diag.log("Play", "loudness scan failed album=${file.first().song.album.id} type=${e.javaClass.simpleName}")
                }
                if (epoch != store.generation) return
                val changes = file.associate { row ->
                    val data = store.read(row.key!!)
                    row.song.id to row.copy(percent = coverage(data), measurement = data?.let { measure(listOf(it)) },
                        failed = data?.complete != true)
                }
                rows.update { list -> list.map { changes[it.song.id] ?: it } }
                val ms = file.sumOf { it.song.duration }
                remaining -= ms
                duration += ms
                elapsed += (System.nanoTime() - start) / 1_000_000
                val complete = changes.values.count { it.complete }
                if (complete != changes.size) {
                    Diag.log("Play", "loudness incomplete album=${file.first().song.album.id} complete=$complete/${changes.size}")
                }
                scan.update { it.copy(done = it.done + complete, failed = it.failed + changes.size - complete,
                    minutes = (elapsed.toDouble() / duration * remaining / 60000).roundToInt().coerceAtLeast(1)) }
                delay(100)
            }
        } finally {
            scan.update { it.copy(scanning = false, current = null, filePercent = null, waiting = null, minutes = null, bytes = store.bytes()) }
            Diag.log("Play", "loudness scan stopped done=${scan.value.done} failed=${scan.value.failed}")
        }
    }
}
