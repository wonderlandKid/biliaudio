package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.player.spectrum.pcmSample
import com.wonderlandkid.biliaudio.player.spectrum.LoudnessBins
import java.nio.ByteBuffer
import kotlin.math.*

internal data class Measurement(val lufs: Double, val peak: Double) {
    fun gain(target: Int, maxBoost: Int = 12, peakLimit: Int = -1): Double {
        if (!lufs.isFinite() || peak <= 0) return 0.0
        val ceiling = peakLimit.toDouble() - 20 * log10(peak)
        return min((target - lufs).coerceAtMost(maxBoost.toDouble()), ceiling)
    }
}

// 每个 100 ms 格子只提交一次完整测量。空洞用 NaN 区分，静音也算已分析。
internal class Slices(val durationMs: Long) {
    init { require(durationMs in 1..86_400_000L) }
    val power = FloatArray(((durationMs + 99) / 100).toInt()) { Float.NaN }
    var peak = 0f
    val complete get() = power.none { it.isNaN() }
    fun merge(other: Slices) {
        require(durationMs == other.durationMs)
        for (i in power.indices) if (power[i].isNaN()) power[i] = other.power[i]
        peak = max(peak, other.peak)
    }
}

// BS.1770 双门限。合并时对所有有效块重新计算相对门限，避免直接平均分贝。
// 离线正常解码至末尾后，容纳编码起始偏移与视频标记尾差。中间缺口和在线片段不补齐。
internal fun Slices.padOfflineEdges(): Int {
    val first = power.indexOfFirst { it.isFinite() }
    if (first !in 0..2) return 0
    val last = power.indexOfLast { it.isFinite() }
    val missing = first + power.lastIndex - last
    if (missing !in 1..10 || missing * 100 > power.size) return 0
    for (i in first..last) if (!power[i].isFinite()) return 0
    power.fill(0f, 0, first)
    power.fill(0f, last + 1)
    return missing
}

// 负零标记文件终点以外的格子。保留缓存长度，计算门限时排除这些格子及跨界窗口。
internal fun Slices.finishAtEof(tailUs: Long, streamDriftUs: Long, discontinuities: Int = 0): Int {
    // 毫秒取整产生的尾差允许 AAC 起始时间戳跳变，仍须验证实际终点与中间覆盖。
    if (discontinuities != 0 && (tailUs > 1_000 || abs(streamDriftUs) > 1_000)) return 0
    if (tailUs !in 1L..10_000_000L || tailUs > durationMs * 50 || abs(streamDriftUs) > 200_000) return 0
    val first = power.indexOfFirst { it.isFinite() }
    val end = power.indexOfLast { it.isFinite() } + 1
    if (first !in 0..2 || end - first < 4 || end == power.size) return 0
    if (abs(durationMs * 1000 - tailUs - end * 100_000L) > 102_000) return 0
    for (i in first until end) if (!power[i].isFinite()) return 0
    power.fill(0f, 0, first)
    power.fill(-0.0f, end)
    return power.size - end
}

internal fun measure(parts: List<Slices>): Measurement? {
    if (parts.isEmpty() || parts.any { !it.complete }) return null
    fun average(gate: Double): Double {
        var sum = 0.0
        var count = 0L
        for (part in parts) {
            val p = part.power
            for (i in 3 until (part.durationMs / 100).toInt()) {
                if (p[i].toRawBits() == Int.MIN_VALUE) break
                val block = (p[i].toDouble() + p[i-1] + p[i-2] + p[i-3]) / 4
                if (block > gate) {
                    sum += block
                    count++
                }
            }
        }
        return if (count == 0L) 0.0 else sum / count
    }
    val absolute = 10.0.pow((-70 + 0.691) / 10)
    val power = average(max(absolute, average(absolute) / 10))
    return Measurement(-0.691 + 10 * log10(power), parts.maxOf { it.peak }.toDouble())
}

private class Filter(
    val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double,
) {
    private var x = 0.0
    private var y = 0.0
    fun apply(v: Double): Double {
        val out = b0 * v + x
        x = b1 * v - a1 * out + y
        y = b2 * v - a2 * out
        return out
    }
}

private fun weighting(rate: Int, shelf: Boolean): Filter {
    val k = tan(PI * (if (shelf) 1681.974450955533 else 38.13547087602444) / rate)
    val q = if (shelf) 0.7071752369554196 else 0.5003270373238773
    val divisor = 1 + k / q + k*k
    val a1 = 2 * (k*k - 1) / divisor
    val a2 = (1 - k/q + k*k) / divisor
    if (!shelf) return Filter(1.0, -2.0, 1.0, a1, a2)
    val h = 10.0.pow(3.999843853973347 / 20)
    val m = h.pow(0.4996667741545416)
    return Filter((h + m*k/q + k*k)/divisor, 2*(k*k-h)/divisor, (h-m*k/q+k*k)/divisor, a1, a2)
}

// 原采样点之外用三相窗化 sinc 插值估计采样间峰值。仅分析线程执行。
private val phases = Array(3) { phase ->
    val taps = DoubleArray(12) { i ->
        val x = i - 5 - (phase + 1) / 4.0
        sin(PI*x) / (PI*x) * (0.5 + 0.5*cos(PI*x/6))
    }
    val total = taps.sum()
    DoubleArray(12) { taps[it] / total }
}

private val halfPhase = arrayOf(phases[1])

private class ChannelMeter(rate: Int) {
    private val interpolation = if (rate >= 88_200) halfPhase else phases
    private val shelf = weighting(rate, true)
    private val cut = weighting(rate, false)
    private val history = DoubleArray(24)
    private var tail = 0
    var peak = 0.0
    fun power(value: Double): Double {
        history[tail] = value
        history[tail + 12] = value
        tail = (tail + 1) % 12
        peak = max(peak, abs(value))
        for (phase in interpolation) {
            var v = 0.0
            for (i in phase.indices) v += phase[i] * history[tail+i]
            peak = max(peak, abs(v))
        }
        val weighted = cut.apply(shelf.apply(value))
        return weighted * weighted
    }
}

internal data class Pcm(val rate: Int, val channels: Int, val bytes: Int, val floating: Boolean) {
    val stride = channels * bytes
    val supported = channels in 1..2 && rate in 8000..384000 && bytes in 1..4
}

internal class Meter(
    val slices: Slices,
    private val waveform: LoudnessBins? = null,
    private val offline: Boolean = false,
) {
    var alignedBlocks = 0
        private set
    var discontinuities = 0
        private set
    private var format: Pcm? = null
    private var filters = emptyArray<ChannelMeter>()
    private var nextFrame = Long.MIN_VALUE
    private var count = 0
    private var sum = 0.0

    fun accept(data: ByteBuffer, offset: Int, size: Int, timeUs: Long, pcm: Pcm) {
        if (!pcm.supported) return
        val rate = pcm.rate
        var frame = (timeUs * rate / 1e6).roundToLong()
        // 离线连续解码以已收帧数为准，容纳封装时间戳的毫秒舍入；跳播仍严格分段。
        val drift = if (format == pcm) abs(frame - nextFrame) else 0L
        val tolerance = if (offline) rate / 500 else 2
        if (format != pcm || drift > tolerance) {
            if (drift > tolerance) discontinuities++
            filters = Array(pcm.channels) { ChannelMeter(rate) }
            format = pcm
            count = 0
            sum = 0.0
        } else {
            if (drift > 2) alignedBlocks++
            frame = nextFrame
        }
        val end = (slices.durationMs * rate + 500) / 1000
        var pos = offset
        val stride = pcm.stride
        var index = (10 * frame.coerceAtLeast(0) / rate).toInt()
        var limit = min(end, ((index + 1L) * rate + 9) / 10)
        while (pos + stride <= offset + size && frame < end) {
            if (frame >= 0) {
                var rawPower = 0.0
                for (channel in filters.indices) {
                    val v = pcmSample(data, pos + channel*pcm.bytes, pcm.bytes, pcm.floating)
                    if (!v.isFinite()) return
                    if (waveform != null) rawPower += v * v
                    sum += filters[channel].power(v.toDouble())
                }
                waveform?.add(frame * 1_000_000L / rate, rawPower / pcm.channels)
                count++
                if (frame + 1 == limit) {
                    val expected = limit - (index.toLong() * rate + 9) / 10
                    if (count >= expected && slices.power[index].isNaN()) {
                        slices.power[index] = (sum / count).toFloat()
                    }
                    index++
                    limit = min(end, ((index + 1L) * rate + 9) / 10)
                    count = 0
                    sum = 0.0
                }
            }
            frame++
            pos += stride
        }
        nextFrame = frame
        for (filter in filters) slices.peak = max(slices.peak, filter.peak.toFloat())
    }
}
