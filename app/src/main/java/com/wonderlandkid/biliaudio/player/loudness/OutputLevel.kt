package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.player.spectrum.pcmSample
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.*

internal fun Double.dbText() = String.format(Locale.ROOT, "%.1f", this)

internal data class Level(val rmsDb: Double, val peakDb: Double)

// 只读即将交给 AudioSink 的 PCM，按采样帧计时，避免暂停和部分写入重复计数。
internal class OutputLevel(private val pcm: Pcm) {
    private var frames = 0
    private var power = 0.0
    private var peak = 0.0
    private var last: Double? = null
    private var windows = 0

    fun accept(data: ByteBuffer, volume: Float): Level? {
        var pos = data.position()
        var report: Level? = null
        while (pos + pcm.stride <= data.limit()) {
            repeat(pcm.channels) {
                val v = pcmSample(data, pos, pcm.bytes, pcm.floating).toDouble() * volume
                if (v.isFinite()) {
                    power += v * v
                    peak = max(peak, abs(v))
                }
                pos += pcm.bytes
            }
            if (++frames == pcm.rate * 3) {
                val rms = 10 * log10(power / (frames * pcm.channels))
                val previous = last
                windows++
                if (previous == null || (windows >= 5 && abs(rms - previous) >= 6)) {
                    report = Level(rms, 20 * log10(peak))
                    last = rms
                    windows = 0
                }
                frames = 0
                power = 0.0
                peak = 0.0
            }
        }
        return report
    }
}
