package com.wonderlandkid.biliaudio.player.spectrum

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val WAVE_BINS = 640
internal const val SPECTRUM_BANDS = 64
internal const val SPECTRUM_INTERVAL_MS = 40
internal const val FFT_SIZE = 2048
internal const val ANALYSIS_RATE = 48_000

internal fun windowSize(rate: Int) =
    ((rate.toLong() * FFT_SIZE + ANALYSIS_RATE - 1) / ANALYSIS_RATE).toInt()

/** 每个时间片累积各声道均方能量。按整曲峰值归一化，保留 42 dB 动态范围。 */
internal class LoudnessBins(private val durationUs: Long) {
    private val energy = DoubleArray(WAVE_BINS)
    private val counts = LongArray(WAVE_BINS)

    init { require(durationUs > 0) }

    fun add(offsetUs: Long, power: Double) {
        if (offsetUs < 0 || offsetUs >= durationUs || !power.isFinite()) return
        val bin = (offsetUs * WAVE_BINS / durationUs).toInt()
        energy[bin] += power
        counts[bin]++
    }

    fun finish(): FloatArray {
        check(counts.any { it > 0 }) { "No audio in track interval" }
        val rms = DoubleArray(WAVE_BINS) { sqrt(energy[it] / counts[it].coerceAtLeast(1)) }
        val peak = rms.max().coerceAtLeast(1e-7)
        return FloatArray(WAVE_BINS) { level(rms[it] / peak, 42.0) }
    }
}

private fun level(amplitude: Double, rangeDb: Double): Float =
    (1.0 + 20.0 * kotlin.math.log10(amplitude.coerceAtLeast(1e-8)) / rangeDb)
        .coerceIn(0.0, 1.0).toFloat()

/** Hann 窗 + 基 2 FFT。低频按频点、高频逐渐加宽，避免低频区出现大量空柱。 */
internal class SpectrumAnalyzer {
    private val real = DoubleArray(FFT_SIZE)
    private val imag = DoubleArray(FFT_SIZE)
    private val window = DoubleArray(FFT_SIZE) { 0.5 - 0.5 * cos(2 * PI * it / FFT_SIZE) }
    private val cosine = DoubleArray(FFT_SIZE / 2) { cos(2 * PI * it / FFT_SIZE) }
    private val sine = DoubleArray(FFT_SIZE / 2) { -sin(2 * PI * it / FFT_SIZE) }
    private val previous = FloatArray(SPECTRUM_BANDS)

    // 排列和频带边界只取决于固定分析参数，无需逐帧重算。
    private val reversedIndices = IntArray(FFT_SIZE) {
        Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(FFT_SIZE))
    }
    private val bandEnds = IntArray(SPECTRUM_BANDS) { band ->
        val lastBin = 20_000 * FFT_SIZE / ANALYSIS_RATE
        val fraction = (band + 1.0) / SPECTRUM_BANDS
        2 + band + ((lastBin - SPECTRUM_BANDS) * fraction.pow(4)).toInt()
    }

    private var converter: SpectrumResampler? = null

    fun analyze(input: FloatArray, rate: Int): FloatArray {
        val samples = if (rate == ANALYSIS_RATE) input else {
            val resampler = converter?.takeIf { it.rate == rate }
                ?: SpectrumResampler(rate).also { converter = it }
            resampler.convert(input)
        }
        transform(samples)
        return readBands()
    }

    private fun transform(samples: FloatArray) {
        imag.fill(0.0)
        for (i in real.indices) {
            real[reversedIndices[i]] = samples[i] * window[i]
        }
        var width = 2
        while (width <= FFT_SIZE) {
            val half = width / 2
            for (base in real.indices step width) {
                for (j in 0 until half) {
                    val a = base + j
                    val b = a + half
                    val k = j * (FFT_SIZE / width)
                    val r = cosine[k] * real[b] - sine[k] * imag[b]
                    val im = sine[k] * real[b] + cosine[k] * imag[b]
                    real[b] = real[a] - r
                    imag[b] = imag[a] - im
                    real[a] += r
                    imag[a] += im
                }
            }
            width *= 2
        }
    }

    private fun readBands(): FloatArray {
        var start = 1 // 跳过直流分量
        return FloatArray(previous.size) { band ->
            val end = bandEnds[band]
            var peak = 0.0
            for (i in start until end) peak = max(peak, real[i] * real[i] + imag[i] * imag[i])
            start = end
            val value = level(4 * sqrt(peak) / FFT_SIZE, 66.0)
            max(value, previous[band] * 0.78f).also { previous[band] = it }
        }
    }
}

/** 只映射整曲显示副本。中位数偏高时拉开强段差异，限制指数以免放大量化噪声。 */
internal fun waveDisplayLevels(values: FloatArray): FloatArray {
    if (values.isEmpty()) return values
    val median = values.sortedArray()[values.size / 2]
    val density = ((median - 0.70f) / 0.26f).coerceIn(0f, 1f)
    if (density == 0f) return values
    val exponent = 1f + 5f * density * density
    val ceiling = 1f - 0.08f * density
    return FloatArray(values.size) { values[it].pow(exponent) * ceiling }
}

internal fun barLevel(values: FloatArray, bar: Int, count: Int): Float {
    val from = bar * values.size / count
    val to = max(from + 1, (bar + 1) * values.size / count)
    var sum = 0f
    for (i in from until to) sum += values[i]
    return sum / (to - from)
}

// 仅转换分析副本。窗化 sinc 在降采样前抑制超声频率折回，系数按采样率复用。
private class SpectrumResampler(val rate: Int) {
    private val cutoff = minOf(1.0, 44_000.0 / rate)
    private val radius = kotlin.math.ceil(8 / cutoff).toInt()
    private val offsets = IntArray(FFT_SIZE)
    private val output = FloatArray(FFT_SIZE)
    private val weights = Array(FFT_SIZE) { i ->
        val position = i.toDouble() * rate / ANALYSIS_RATE
        val start = position.toInt() - radius + 1
        offsets[i] = start
        val taps = FloatArray(radius * 2) { j ->
            val distance = start + j - position
            val x = PI * distance * cutoff
            val sinc = if (x == 0.0) 1.0 else sin(x) / x
            (sinc * (0.5 + 0.5 * cos(PI * distance / radius))).toFloat()
        }
        val sum = taps.sum()
        for (j in taps.indices) taps[j] /= sum
        taps
    }

    fun convert(input: FloatArray): FloatArray {
        for (i in output.indices) {
            val taps = weights[i]
            val start = offsets[i]
            var value = 0f
            for (j in taps.indices) {
                value += input[(start + j).coerceIn(0, input.lastIndex)] * taps[j]
            }
            output[i] = value
        }
        return output
    }
}
