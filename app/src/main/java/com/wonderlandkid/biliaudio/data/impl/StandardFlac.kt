package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import com.wonderlandkid.biliaudio.player.loudness.Pcm
import com.wonderlandkid.biliaudio.player.spectrum.DecodeObserver
import com.wonderlandkid.biliaudio.player.spectrum.decodeWave
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** 只读完整的本地分 P。系统编码器返回原生 FLAC 帧，输出不经过播放增益。 */
internal suspend fun standardFlac(context: Context, source: File, target: File, progress: (Long, Long?) -> Unit) {
    val job = currentCoroutineContext()
    var encoder: FlacEncoder? = null
    var filter: FlacPcm? = null
    var input: Pcm? = null
    var duration: Long? = null
    val reader = object : DecodeObserver {
        override fun prepare(format: MediaFormat) {
            check(format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_FLAC) { "源音轨不是 FLAC" }
            if (format.containsKey(MediaFormat.KEY_DURATION)) duration = format.getLong(MediaFormat.KEY_DURATION)
            // 原生 16 位流按整型解码，避免同采样率重编码时重复加抖动。
            val header = format.getByteBuffer("csd-0")?.duplicate()
            val packed = when (header?.remaining()) {
                34 -> header.getLong(header.position() + 10)
                42 -> header.getLong(header.position() + 18)
                else -> null
            }
            val bits = packed?.let { ((it ushr 36) and 31).toInt() + 1 }
            if (bits != 16) format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            progress(0, duration)
        }
        override suspend fun checkpoint() = job.ensureActive()
        override fun reachedEnd(durationUs: Long?) = Unit
        override fun pcm(data: ByteBuffer, offset: Int, size: Int, timeUs: Long, format: Pcm) {
            if (input == null) {
                check(format.supported) { "不支持此 FLAC 声道或位深" }
                input = format
                filter = FlacPcm(format)
                encoder = FlacEncoder(target, standardRate(format.rate), format.channels)
                encoder.start()
            }
            check(format == input && size % format.stride == 0)
            var consumed = 0
            while (consumed < size) {
                val chunk = minOf(size - consumed, 8192 * format.stride)
                encoder!!.write(filter!!.process(data, offset + consumed, chunk))
                consumed += chunk
            }
            progress(timeUs, duration)
        }
    }
    try {
        decodeWave(context, Uri.fromFile(source), 0, Long.MAX_VALUE / 2, reader)
        val writer = checkNotNull(encoder) { "未解码到音频" }
        writer.write(filter!!.process(null))
        writer.finish(duration)
    } finally {
        encoder?.close()
    }
    job.ensureActive()
}

private class FlacEncoder(target: File, private val rate: Int, private val channels: Int) {
    private val file = RandomAccessFile(target, "rw")
    private lateinit var codec: MediaCodec
    private val info = MediaCodec.BufferInfo()
    private var frames = 0L
    private var lastWork = 0L
    private var done = false

    fun start() {
        file.setLength(0)
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_FLAC)
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_FLAC, rate, channels)
        format.setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        lastWork = SystemClock.elapsedRealtime()
    }

    private fun drain(waitUs: Long) {
        check(SystemClock.elapsedRealtime() - lastWork < 10000) { "FLAC 编码超时" }
        val slot = codec.dequeueOutputBuffer(info, waitUs)
        if (slot < 0) return
        try {
            if (info.size > 0) {
                val bytes = checkNotNull(codec.getOutputBuffer(slot))
                while (bytes.hasRemaining()) file.channel.write(bytes)
            }
            done = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            lastWork = SystemClock.elapsedRealtime()
        } finally {
            codec.releaseOutputBuffer(slot, false)
        }
    }

    fun write(data: ByteBuffer?) {
        while (data == null || data.hasRemaining()) {
            val slot = codec.dequeueInputBuffer(0)
            if (slot < 0) {
                drain(3000)
                continue
            }
            val buffer = checkNotNull(codec.getInputBuffer(slot))
            val count = minOf(buffer.remaining() / (channels * 2) * (channels * 2), data?.remaining() ?: 0)
            if (data != null) {
                check(count > 0)
                buffer.put(data.array(), data.position(), count)
                data.position(data.position() + count)
            }
            codec.queueInputBuffer(slot, 0, count, frames * 1000000 / rate,
                if (data == null) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            frames += count / (2 * channels)
            lastWork = SystemClock.elapsedRealtime()
            drain(0)
            if (data == null) break
        }
    }

    fun finish(expectedUs: Long?) {
        write(null)
        while (!done) drain(3000)
        check(frames > 0 && file.length() > 42)
        val duration = frames * 1000000 / rate
        if (expectedUs != null && expectedUs > 0) check(kotlin.math.abs(duration - expectedUs) < 150000) { "源音轨时长不完整" }
        // 流式编码无法预知长度。补齐 STREAMINFO 的低 36 位，供分曲 seek 和响度扫描使用。
        file.seek(0)
        check(file.readInt() == 0x664c6143 && file.readByte().toInt() and 127 == 0) { "FLAC 文件头无效" }
        file.seek(18)
        val packed = file.readLong()
        check(((packed ushr 36) and 31L) == 15L) { "FLAC 输出位深异常" }
        file.seek(18)
        file.writeLong((packed and -0x1000000000L) or frames)
        val probe = MediaExtractor()
        try {
            probe.setDataSource(file.fd)
            val format = probe.getTrackFormat(0)
            check(format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == rate &&
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == channels &&
                kotlin.math.abs(format.getLong(MediaFormat.KEY_DURATION) - duration) < 1000) { "FLAC 输出校验失败" }
        } finally {
            probe.release()
        }
    }

    fun close() {
        try { if (::codec.isInitialized) codec.release() } finally { file.close() }
    }
}
