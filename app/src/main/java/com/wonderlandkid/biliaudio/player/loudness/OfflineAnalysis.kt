package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.player.spectrum.*
import kotlinx.coroutines.*
import java.nio.ByteBuffer

internal class OfflineAnalysis(
    private val context: Context,
    private val waves: SeekVisualization,
    private val store: LoudnessStore,
    private val buffering: () -> Boolean,
) {
    private inner class Part(val song: Song, origin: Long, val source: SeekVisualization.Source) {
        val start = (song.start - origin) * 1000
        val end = start + song.duration * 1000
        val bins = if (waves.hasWave(song.track, source)) null else LoudnessBins(end - start)
        val meter = Meter(Slices(song.duration), bins, offline = true)
    }

    suspend fun awaitCapacity() {
        while (buffering()) delay(1000)
    }

    private inner class Reader(val parts: List<Part>, val progress: (Int) -> Unit) : DecodeObserver {
        var positionUs = 0L
            private set
        var eofUs: Long? = null
            private set
        override fun reachedEnd(durationUs: Long?) { eofUs = durationUs }

        val lengthUs = parts.maxOf { it.end }
        override suspend fun checkpoint() {
            // 整轨解码也要定期响应取消和温控。
            yield()
            progress(filePercent(positionUs, lengthUs))
            awaitCapacity()
        }

        private var first = 0
        private var last = 0
        override fun pcm(data: ByteBuffer, offset: Int, size: Int, timeUs: Long, format: Pcm) {
            require(format.supported)
            val end = timeUs + size / format.stride * 1_000_000L / format.rate
            positionUs = maxOf(positionUs, end)
            while (first < parts.size && parts[first].end <= timeUs) first++
            last = first
            while (last < parts.size && parts[last].start < end) {
                val part = parts[last++]
                part.meter.accept(data, offset, size, timeUs - part.start, format)
            }
        }

    }

    suspend fun decodeFile(
        missing: List<Pair<Song, SeekVisualization.Source>>,
        epoch: Long,
        parallel: Boolean,
        progress: (Int) -> Unit,
        cacheRevision: Long = audioCacheChanges.value,
        finished: (Song, String) -> Unit,
    ) {
        awaitCapacity()
        // 以最早切点为时间原点，跨切点的缓冲区由相邻分曲各自裁剪。
        val origin = missing.first().first.start
        val parts = missing.map { Part(it.first, origin, it.second) }
        // 自动扫描沿用低优先级线程，只有手动多任务时需要并发。
        val reader = Reader(parts, progress)
        withContext(if (parallel) Dispatchers.Default else kotlin.coroutines.EmptyCoroutineContext) {
            decodeWave(context, parts.first().source.uri, origin * 1000, reader.lengthUs, reader)
        }
        // 缓存升级会原地替换同一路径，避免把新文件的测量写到旧音质下。
        val firstPart = parts.first()
        if (cacheRevision != audioCacheChanges.value && !firstPart.song.album.isLocal) {
            val song = firstPart.song
            if (waves.Sources().source(song.track, song.album) != firstPart.source) {
                Diag.log("Loudness", "discard replaced cache album=${song.album.id} cid=${song.page.cid}")
                return
            }
        }
        val aligned = parts.sumOf { it.meter.alignedBlocks }
        val gaps = parts.sumOf { it.meter.discontinuities }
        if (aligned + gaps > 0) Diag.log("Play", "loudness timing album=${parts.first().song.album.id} aligned=$aligned gaps=$gaps")
        for (part in parts) {
            currentCoroutineContext().ensureActive()
            val key = part.song.key(part.source.quality)
            val slices = part.meter.slices
            val first = slices.power.indexOfFirst { it.isFinite() }
            val eof = reader.eofUs
            val tail = part.end - reader.positionUs
            val padded = if (eof != null && tail > 0 && part.end == reader.lengthUs) {
                val excluded = slices.finishAtEof(tail, eof - origin * 1000 - reader.positionUs,
                    discontinuities = part.meter.discontinuities)
                Diag.log("Play", "loudness eof song=${part.song.id} tailUs=$tail excludedBins=$excluded")
                0
            } else slices.padOfflineEdges()
            if (padded > 0 || !slices.complete) {
                Diag.log("Play", "loudness coverage song=${part.song.id} firstBin=$first paddedMs=${padded * 100} " +
                    "missing=${slices.power.count { it.isNaN() }}/${slices.power.size}")
            }
            if (store.save(key, slices, epoch)) {
                finished(part.song, part.source.quality)
                part.bins?.let { waves.saveWave(part.song.track, part.source, it.finish()) }
            }
        }
    }
}
