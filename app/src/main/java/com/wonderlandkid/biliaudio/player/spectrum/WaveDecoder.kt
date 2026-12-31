package com.wonderlandkid.biliaudio.player.spectrum

import android.content.Context
import com.wonderlandkid.biliaudio.player.loudness.Pcm
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import com.wonderlandkid.biliaudio.player.flacInputBufferSize
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 只接受本地文件与 SAF。独立解码当前分曲，绝不发起音频下载。 */
internal interface DecodeObserver {
    fun prepare(format: MediaFormat) {}
    fun reachedEnd(durationUs: Long?)
    suspend fun checkpoint()
    fun pcm(data: ByteBuffer, offset: Int, size: Int, timeUs: Long, format: Pcm)
}

internal suspend fun decodeWave(
    context: Context, uri: Uri, startUs: Long, durationUs: Long, observer: DecodeObserver? = null,
): FloatArray {
    val extractor = MediaExtractor()
    try {
        when (uri.scheme) {
            "file" -> extractor.setDataSource(requireNotNull(uri.path))
            "content" -> extractor.setDataSource(context, uri, null)
            else -> error("Expected offline audio")
        }
        val index = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        observer?.prepare(format)
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        if (mime == "audio/flac") {
            val key = MediaFormat.KEY_MAX_INPUT_SIZE
            format.setInteger(key, flacInputBufferSize(if (format.containsKey(key)) format.getInteger(key) else 0))
        }
        val origin = extractor.sampleTime.coerceAtLeast(0)
        val start = origin + startUs
        if (startUs > 0) extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val reader = WaveReader(start, durationUs, observer)
        if (mime == "audio/raw") {
            val data = ByteBuffer.allocateDirect(1024 * 1024)
            while (extractor.sampleTime in 0 until start + durationUs) {
                currentCoroutineContext().ensureActive()
                data.clear()
                val size = extractor.readSampleData(data, 0)
                if (size < 0) break
                reader.accept(data, 0, size, extractor.sampleTime, format)
                if (!extractor.advance()) break
            }
        } else {
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                reader.read(extractor, codec)
            } finally {
                codec.release()
            }
        }
        if (extractor.sampleTime < 0) {
            observer?.reachedEnd(if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else null)
        }
        return reader.bins?.finish() ?: FloatArray(0)
    } finally {
        extractor.release()
    }
}

private class WaveReader(private val start: Long, duration: Long, private val observer: DecodeObserver?) {
    val bins = if (observer == null) LoudnessBins(duration) else null
    private val end = start + duration

    suspend fun read(extractor: MediaExtractor, codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var eos = false
        var lastWork = SystemClock.elapsedRealtime()
        var output: MediaFormat? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            check(SystemClock.elapsedRealtime() - lastWork < 5000) { "Audio decoder stalled" }
            val input = if (eos) -1 else codec.dequeueInputBuffer(0)
            if (input >= 0) {
                val time = extractor.sampleTime
                val size = if (time < 0 || time >= end) -1 else
                    extractor.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
                eos = size < 0
                if (eos) {
                    codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } else {
                    codec.queueInputBuffer(input, 0, size, time, 0)
                    extractor.advance()
                }
                lastWork = SystemClock.elapsedRealtime()
            }
            val slot = codec.dequeueOutputBuffer(info, if (input < 0) 3000L else 0L)
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) output = codec.outputFormat
            if (slot < 0) continue
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    accept(requireNotNull(codec.getOutputBuffer(slot)), info.offset, info.size,
                        info.presentationTimeUs, output ?: codec.outputFormat)
                }
            } finally {
                codec.releaseOutputBuffer(slot, false)
            }
            lastWork = SystemClock.elapsedRealtime()
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }

    private var blocks = 0

    suspend fun accept(data: ByteBuffer, offset: Int, size: Int, time: Long, format: MediaFormat) {
        if (++blocks % 128 == 0) observer?.checkpoint()
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
            format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
        val bytes = when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            else -> error("Unsupported PCM")
        }
        data.order(ByteOrder.LITTLE_ENDIAN)
        val stride = channels * bytes
        observer?.pcm(data, offset, size, time - start, Pcm(rate, channels, bytes, encoding == AudioFormat.ENCODING_PCM_FLOAT))
        val bins = bins ?: return
        for (frame in 0 until size / stride) {
            var power = 0.0
            for (channel in 0 until channels) {
                val value = pcmSample(data, offset + frame * stride + channel * bytes, bytes,
                    encoding == AudioFormat.ENCODING_PCM_FLOAT)
                power += value * value
            }
            val relative = time - start + frame * 1_000_000L / rate
            bins.add(relative, power / channels)
        }
    }
}
