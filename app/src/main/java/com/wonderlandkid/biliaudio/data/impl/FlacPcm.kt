package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.player.loudness.Pcm
import com.wonderlandkid.biliaudio.player.spectrum.pcmSample
import java.nio.ByteBuffer
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun standardRate(rate: Int): Int = when (rate) {
    44100, 88200, 176400, 352800 -> 44100
    48000, 96000, 192000, 384000 -> 48000
    in 8000..48000 -> rate
    else -> error("暂不支持 ${rate} Hz 转换")
}

/** 整数倍抽取。跨解码块保留 FIR 历史，首尾补零抵消滤波器延时，避免移动分曲点。 */
internal class FlacPcm(private val pcm: Pcm) {
    private val ratio = pcm.rate / standardRate(pcm.rate)
    private val half = if (ratio == 1) 0 else 32 * ratio
    private val taps = FloatArray(2 * half + 1) { i ->
        val x = i - half
        if (half == 0) 1f else {
            val cutoff = 0.91 / ratio
            val angle = PI * x / half
            val window = 0.42 + 0.5 * cos(angle) + 0.08 * cos(2 * angle)
            (window * if (x == 0) cutoff else sin(PI * cutoff * x) / (PI * x)).toFloat()
        }
    }.apply {
        val sum = sum()
        for (i in indices) this[i] /= sum
    }
    private val history = Array(pcm.channels) { FloatArray(taps.size * 2) }
    private val random = Random(0)
    private var position = 0
    private var next = half
    private val buffer = ByteBuffer.allocate(8192 * 2 * pcm.channels).order(java.nio.ByteOrder.LITTLE_ENDIAN)

    fun process(data: ByteBuffer?, offset: Int = 0, size: Int = 0): ByteBuffer {
        val frames = if (data == null) half else size / pcm.stride
        buffer.clear()
        for (i in 0 until frames) {
            for (c in history.indices) {
                val samples = history[c]
                val v = if (data == null) 0f else pcmSample(data, offset + i * pcm.stride + c * pcm.bytes, pcm.bytes, pcm.floating)
                samples[position] = v
                samples[position + taps.size] = v
            }
            if (++position == taps.size) position = 0
            if (next-- > 0) continue
            next = ratio - 1
            for (samples in history) {
                var value = samples[position + half] * taps[half]
                for (k in 0 until half) {
                    value += (samples[position + k] + samples[position + 2 * half - k]) * taps[k]
                }
                val dither = if (half > 0 || pcm.bytes > 2) random.nextFloat() - random.nextFloat() else 0f
                buffer.putShort((value * 32768 + dither).roundToInt().coerceIn(-32768, 32767).toShort())
            }
        }
        buffer.flip()
        return buffer
    }
}
