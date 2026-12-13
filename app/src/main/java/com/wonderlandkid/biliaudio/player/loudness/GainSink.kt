package com.wonderlandkid.biliaudio.player.loudness

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.wonderlandkid.biliaudio.player.TrackTrim
import com.wonderlandkid.biliaudio.player.spectrum.pcmSample
import com.wonderlandkid.biliaudio.util.Diag
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.*

internal fun scalePcm(input: ByteBuffer, output: ByteBuffer, format: Pcm, gain: Double) {
    output.clear()
    var pos = input.position()
    while (pos + format.bytes <= input.limit()) {
        val sample = pcmSample(input, pos, format.bytes, format.floating)
        val value = if (sample.isFinite()) (sample * gain).coerceIn(-1.0, 1.0) else 0.0
        when {
            format.floating -> output.putFloat(value.toFloat())
            format.bytes == 1 -> output.put((128 + value * 128).roundToInt().coerceIn(0, 255).toByte())
            format.bytes == 2 -> output.putShort((value * 32768).roundToInt().coerceAtMost(32767).toShort())
            format.bytes == 3 -> {
                val v = (value * 8388608).roundToInt().coerceAtMost(8388607)
                output.put(v.toByte()).put((v shr 8).toByte()).put((v shr 16).toByte())
            }
            else -> output.putInt((value * 2147483648.0).roundToInt())
        }
        pos += format.bytes
    }
    output.flip()
}

@UnstableApi
internal class GainSink(delegate: AudioSink, private val manager: Normalization) : ForwardingAudioSink(delegate) {
    private var ticket: Ticket? = null
    private var origin = 0L
    private var pcm = Pcm(0, 0, 0, false)
    private var scaled = ByteBuffer.allocateDirect(0)
    private var pending = false
    private var volume = 1f
    private var trim = Int.MIN_VALUE
    private var plan: GainPlan? = null
    private var gain = 1.0
    private var level: OutputLevel? = null
    private var legacy = 1f

    fun attach(item: Ticket?, start: Long) {
        ticket = item
        origin = start
        trim = Int.MIN_VALUE
        plan = null
        manager.playing = null
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        super.configure(audioSinkConfig)
        val f = audioSinkConfig.format
        val bytes = when (f.pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
        pcm = Pcm(f.sampleRate, f.channelCount, if (f.sampleMimeType == MimeTypes.AUDIO_RAW) bytes else 0,
            f.pcmEncoding == C.ENCODING_PCM_FLOAT)
        trim = Int.MIN_VALUE
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        super.setVolume(volume * legacy)
    }

    private fun update(item: Ticket) {
        trim = item.trim
        if (plan == null) plan = item.snapshot()
        val p = plan
        manager.playing = p?.key
        val result = p?.measurement?.takeIf { pcm.supported && it.lufs.isFinite() }
        if (result == null) {
            gain = 1.0
            legacy = TrackTrim.gain(trim)
            manager.now.value = when {
                p == null -> "归一化未启用"
                p.collect && manager.options.value.online -> "正在积累响度数据"
                else -> "等待完整分析"
            }
        } else {
            legacy = 1f
            gain = 10.0.pow(result.gain(p.target, trim) / 20)
            manager.now.value = String.format(Locale.ROOT, "归一化 %+.1f dB · 合计 %+.1f dB",
                result.gain(p.target), result.gain(p.target, trim))
        }
        setVolume(volume)
        level = null
        if (!Diag.enabled) return
        val applied = 20 * log10(gain * legacy)
        val reason = when {
            item.modeName == "OFF" -> "off"
            !pcm.supported -> "unsupported"
            p == null -> "noPlan"
            result != null -> "active"
            p.measurement != null -> "silent"
            item.modeName == "GROUP" -> "groupUnavailable"
            else -> "incomplete"
        }
        val track = p?.track?.lufs
        Diag.log("Loudness", "apply album=${item.song.album.id} track=${item.song.track.id} " +
            "source=${item.source} mode=${item.modeName} state=$reason target=${p?.target} " +
            "trackLUFS=${track?.dbText()} refLUFS=${result?.lufs?.dbText()} " +
            "refPeakDbTP=${result?.let { (20 * log10(it.peak)).dbText() }} " +
            "autoDb=${p?.let { result?.gain(it.target)?.dbText() }} trimDb=$trim appliedDb=${applied.dbText()} " +
            "estTrackLUFS=${track?.plus(applied)?.dbText()}")
    }

    override fun flush() {
        pending = false
        level = null
        super.flush()
    }

    override fun reset() {
        pending = false
        level = null
        super.reset()
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val item = ticket ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // Media3 部分写入时会传回同一个 buffer。采样、增益处理都只执行一次。
        if (!pending) {
            if (plan?.key != item.plan?.key) {
                plan = null
                trim = Int.MIN_VALUE
            }
            if (item.trim != trim) update(item)
            val p = plan
            if (pcm.supported && p?.collect == true && manager.options.value.online && manager.options.value.enabled) {
                manager.live.offer(p.key, buffer, presentationTimeUs - origin, pcm)
            }
            if (gain != 1.0) {
                if (scaled.capacity() < buffer.remaining()) {
                    scaled = ByteBuffer.allocateDirect(buffer.remaining()).order(ByteOrder.LITTLE_ENDIAN)
                }
                scalePcm(buffer, scaled, pcm, gain)
            }
            if (Diag.enabled && pcm.supported) {
                val meter = level ?: OutputLevel(pcm).also { level = it }
                meter.accept(if (gain == 1.0) buffer else scaled, volume * legacy)?.let {
                    Diag.log("Loudness", "output album=${item.song.album.id} track=${item.song.track.id} " +
                        "rms3sDbFS=${it.rmsDb.dbText()} peak3sDbFS=${it.peakDb.dbText()}")
                }
            } else level = null
            pending = true
        }
        val done = super.handleBuffer(if (gain == 1.0) buffer else scaled, presentationTimeUs, encodedAccessUnitCount)
        if (done) {
            if (gain != 1.0) buffer.position(buffer.limit())
            pending = false
        }
        return done
    }
}
