package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import android.os.PowerManager
import android.os.Build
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

    // 以同一个文件的最早切点为时间原点，跨切点的缓冲区交给相邻两首各自裁剪。
    private val power = context.getSystemService(PowerManager::class.java)

    private suspend fun awaitCapacity() {
        while (buffering() || (Build.VERSION.SDK_INT >= 29 &&
                power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE)) delay(1000)
    }

    private inner class Reader(val parts: List<Part>) : DecodeObserver {
        override suspend fun checkpoint() = awaitCapacity()

        private var first = 0
        private var last = 0
        override fun pcm(data: ByteBuffer, offset: Int, size: Int, timeUs: Long, format: Pcm) {
            require(format.supported)
            val end = timeUs + size / format.stride * 1_000_000L / format.rate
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

    suspend fun run(songs: List<Song>, epoch: Long, finished: (Song, String) -> Unit) {
        for (group in songs.groupBy { it.page.bvid to it.page.cid }.values) {
            currentCoroutineContext().ensureActive()
            val available = group.mapNotNull { song ->
                runCatching { waves.source(song.track, song.album) }.getOrNull()?.let { song to it }
            }
            for (file in available.groupBy { it.second.uri }.values) {
                val missing = file.filter { (song, source) ->
                    val done = store.read(song.key(source.quality))?.complete == true
                    if (done) finished(song, source.quality)
                    !done
                }.sortedBy { it.first.start }
                if (missing.isEmpty()) continue
                awaitCapacity()
                try {
                    decodeFile(missing, epoch, finished)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.wonderlandkid.biliaudio.util.Diag.log("Play", "loudness scan failed ${e.javaClass.simpleName}")
                }
                delay(100)
            }
        }
    }

    suspend fun decodeFile(
        missing: List<Pair<Song, SeekVisualization.Source>>,
        epoch: Long,
        finished: (Song, String) -> Unit,
    ) {
        val origin = missing.first().first.start
        val parts = missing.map { Part(it.first, origin, it.second) }
        waves.decoder.withLock {
            decodeWave(context, parts.first().source.uri, origin * 1000, parts.maxOf { it.end }, Reader(parts))
            for (part in parts) {
                currentCoroutineContext().ensureActive()
                val key = part.song.key(part.source.quality)
                if (store.save(key, part.meter.slices, epoch)) {
                    finished(part.song, part.source.quality)
                    waves.saveWave(part.song.track, part.source, part.bins.finish())
                }
            }
        }
    }
}
