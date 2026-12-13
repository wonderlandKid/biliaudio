package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.player.spectrum.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.nio.ByteBuffer

internal class OfflineAnalysis(
    private val context: Context,
    private val waves: SeekVisualization,
    private val store: LoudnessStore,
    private val buffering: () -> Boolean,
) {
    private class Part(val song: Song, origin: Long, val source: SeekVisualization.Source) {
        val start = (song.start - origin) * 1000
        val end = start + song.duration * 1000
        val bins = LoudnessBins(end - start)
        val meter = Meter(Slices(song.duration))
    }

    private suspend fun awaitCapacity() {
        while (buffering()) delay(1000)
    }

    private inner class Reader(val parts: List<Part>, val progress: (Int) -> Unit) : DecodeObserver {
        private var positionUs = 0L
        private val lengthUs = parts.maxOf { it.end }
        override suspend fun checkpoint() {
            // 请求与解码共用单线程，主动让出执行权，整轨解码期间也能响应暂停和补扫。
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

        override fun power(timeUs: Long, value: Double) {
            for (i in first until last) parts[i].bins.add(timeUs - parts[i].start, value)
        }
    }

    suspend fun decodeFile(
        missing: List<Pair<Song, SeekVisualization.Source>>,
        epoch: Long,
        waitingForDecoder: (Boolean) -> Unit = {},
        progress: (Int) -> Unit = {},
        finished: (Song, String) -> Unit,
    ) {
        awaitCapacity()
        // 以最早切点为时间原点，跨切点的缓冲区由相邻分曲各自裁剪。
        val origin = missing.first().first.start
        val parts = missing.map { Part(it.first, origin, it.second) }
        waitingForDecoder(true)
        waves.decoder.withLock {
            waitingForDecoder(false)
            awaitCapacity()
            decodeWave(context, parts.first().source.uri, origin * 1000, parts.maxOf { it.end }, Reader(parts, progress))
            for (part in parts) {
                currentCoroutineContext().ensureActive()
                val key = part.song.key(part.source.quality)
                val slices = part.meter.slices
                val first = slices.power.indexOfFirst { it.isFinite() }
                val padded = slices.padOfflineEdges()
                if (padded > 0 || !slices.complete) {
                    Diag.log("Play", "loudness coverage song=${part.song.id} firstBin=$first paddedMs=${padded * 100} " +
                        "missing=${slices.power.count { it.isNaN() }}/${slices.power.size}")
                }
                if (store.save(key, slices, epoch)) {
                    finished(part.song, part.source.quality)
                    waves.saveWave(part.song.track, part.source, part.bins.finish())
                }
            }
        }
    }
}
