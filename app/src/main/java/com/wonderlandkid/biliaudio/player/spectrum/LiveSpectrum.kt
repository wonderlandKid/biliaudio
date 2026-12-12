package com.wonderlandkid.biliaudio.player.spectrum

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicReferenceArray

private val supportedRates = 8_000..384_000

private data class Window(val timeUs: Long, val rate: Int, val samples: FloatArray)

// 解码可能提前数百毫秒。按输出时钟选择最近已播放的窗口，不让频谱跟着预读跑。
private class History {
    private val frames = AtomicReferenceArray<Window>(40)
    private var next = 0
    private data class Anchor(val positionUs: Long, val nanos: Long)
    @Volatile private var anchor: Anchor? = null

    fun sync(positionUs: Long) {
        if (positionUs != anchor?.positionUs) anchor = Anchor(positionUs, System.nanoTime())
    }

    fun publish(frame: Window) {
        frames.set(next, frame)
        next = (next + 1) % frames.length()
    }

    fun current(): Window? {
        // 输出时钟可能只在查询进度时更新。仅在短间隔内推进窗口选择，避免长时间停留于同一帧。
        val clock = anchor ?: return null
        if (clock.positionUs == Long.MIN_VALUE) return null
        val elapsedUs = (System.nanoTime() - clock.nanos) / 1000
        if (elapsedUs > 400_000L) return null
        val now = clock.positionUs + elapsedUs
        var best: Window? = null
        for (i in 0 until frames.length()) {
            val frame = frames.get(i) ?: continue
            if (frame.timeUs <= now && now - frame.timeUs < 160_000 &&
                (best == null || frame.timeUs > best.timeUs)
            ) best = frame
        }
        return best
    }
}

internal object LiveSpectrum {
    private val active = AtomicReference<History?>()

    // 仅前台播放页订阅。切歌和暂停时丢弃采样，音频线程不等待 FFT。
    fun levels() = flow {
        val history = History()
        val analyzer = SpectrumAnalyzer()
        active.set(history)
        try {
            var last: Window? = null
            while (currentCoroutineContext().isActive) {
                val frame = history.current()
                if (frame !== last) {
                    emit(if (frame == null) FloatArray(SPECTRUM_BANDS) else analyzer.analyze(frame.samples, frame.rate))
                    last = frame
                }
                delay(SPECTRUM_INTERVAL_MS.toLong())
            }
        } finally {
            active.compareAndSet(history, null)
        }
    }.flowOn(Dispatchers.Default)

    @UnstableApi
    class Sink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
        private var channels = 0
        private var rate = 0
        private var encoding = 0
        private var history: History? = null
        private var startUs = Long.MIN_VALUE
        private var filled = 0
        private var samples = FloatArray(0)

        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
            super.configure(audioSinkConfig)
            val format = audioSinkConfig.format
            rate = format.sampleRate
            channels = format.channelCount
            encoding = if (format.sampleMimeType == MimeTypes.AUDIO_RAW) format.pcmEncoding else 0
            resetWindow()
        }

        private fun resetWindow() {
            lastBufferUs = Long.MIN_VALUE
            if (rate in supportedRates) samples = FloatArray(windowSize(rate))
            filled = 0
            startUs = Long.MIN_VALUE
        }

        override fun flush() {
            resetWindow()
            super.flush()
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val position = super.getCurrentPositionUs(sourceEnded)
            active.get()?.sync(position)
            return position
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            val target = active.get()
            if (target == null) {
                history = null
            } else if (channels in 1..32 && rate in supportedRates) {
                if (history !== target) {
                    history = target
                    resetWindow()
                }
                if (presentationTimeUs != lastBufferUs) {
                    lastBufferUs = presentationTimeUs
                    sample(target, buffer, presentationTimeUs)
                }
            }
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        private var lastBufferUs = Long.MIN_VALUE

        private fun sample(target: History, buffer: ByteBuffer, pts: Long) {
            val bytes = when (encoding) {
                C.ENCODING_PCM_16BIT -> 2
                C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
                C.ENCODING_PCM_24BIT -> 3
                C.ENCODING_PCM_8BIT -> 1
                else -> return
            }
            val stride = channels * bytes
            val frames = buffer.remaining() / stride
            var i = 0
            while (i < frames) {
                if (filled == 0) startUs = pts + i * 1_000_000L / rate
                val end = minOf(frames, i + samples.size - filled)
                while (i < end) {
                    val offset = buffer.position() + i++ * stride
                    var mono = 0f
                    for (c in 0 until channels) {
                        val v = pcmSample(buffer, offset + c * bytes, bytes, encoding == C.ENCODING_PCM_FLOAT)
                        mono += v
                    }
                    samples[filled++] = mono / channels
                }
                if (filled == samples.size) {
                    target.publish(Window(startUs, rate, samples))
                    // 42.67ms 窗口按 40ms 步长重叠，发布过的数组不再写入。
                    val hop = rate * SPECTRUM_INTERVAL_MS / 1_000
                    filled = samples.size - hop
                    samples = samples.copyInto(FloatArray(samples.size), startIndex = hop)
                    startUs = pts + (i - filled) * 1_000_000L / rate
                }
            }
        }
    }
}

internal fun pcmSample(data: ByteBuffer, index: Int, bytes: Int, floating: Boolean): Float = when {
    floating -> data.getFloat(index)
    bytes == 1 -> ((data.get(index).toInt() and 255) - 128) / 128f
    bytes == 2 -> data.getShort(index) / 32768f
    bytes == 3 -> ((data.get(index + 2).toInt() shl 16) or
        ((data.get(index + 1).toInt() and 255) shl 8) or (data.get(index).toInt() and 255)) / 8388608f
    else -> data.getInt(index) / 2147483648f
}
