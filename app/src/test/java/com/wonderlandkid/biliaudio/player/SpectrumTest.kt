package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.player.spectrum.*
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class SpectrumTest {
    @Test fun frequencyMovesRightAsPitchRises() {
        fun peak(hz: Int): Int {
            val samples = FloatArray(FFT_SIZE) { sin(2 * PI * hz * it / 48000).toFloat() }
            val values = SpectrumAnalyzer().analyze(samples, 48000)
            assertTrue(values.max() > 0.95f)
            return values.indices.maxBy { values[it] }
        }
        assertTrue(peak(220) < peak(1000))
        assertTrue(peak(1000) < peak(8000))
        assertTrue(SpectrumAnalyzer().analyze(FloatArray(windowSize(96000)), 96000).all { it == 0f })
    }

    @Test fun bassPeaksStayAlignedAcrossSourceRates() {
        for (rate in listOf(44100, 48000, 96000, 192000)) {
            for (bin in listOf(1, 2, 4, 8)) {
                val samples = FloatArray(windowSize(rate)) {
                    sin(2 * PI * bin * ANALYSIS_RATE * it / FFT_SIZE / rate).toFloat()
                }
                val bands = SpectrumAnalyzer().analyze(samples, rate)
                assertEquals(bin - 1, bands.indices.maxBy { bands[it] })
                assertTrue(bands.max() > 0.95f)
            }
        }
    }

    @Test fun ultrasonicToneDoesNotFoldIntoBass() {
        val samples = FloatArray(windowSize(96000)) { sin(2 * PI * 47900 * it / 96000).toFloat() }
        assertTrue(SpectrumAnalyzer().analyze(samples, 96000).max() < 0.1f)
    }

    @Test fun loudnessIsTimeOrderedAndExcludesNeighbours() {
        val bins = LoudnessBins(640_000)
        bins.add(-1, 1.0)
        bins.add(640_000, 1.0)
        bins.add(0, 0.01)
        bins.add(500, 0.01)
        bins.add(1000, 0.0001)
        val levels = bins.finish()
        assertEquals(1f, levels[0], 0.001f)
        assertEquals(1f - 20f / 42f, levels[1], 0.001f)
        assertEquals(0f, levels.last(), 0f)
    }

    @Test fun silenceAndResamplingRemainBounded() {
        val bins = LoudnessBins(1000)
        bins.add(0, 0.0)
        assertTrue(bins.finish().all { it == 0f })
        val values = floatArrayOf(0f, 0.5f, 1f)
        assertEquals(0.5f, barLevel(values, 0, 1), 0f)
        assertEquals(1f, barLevel(values, 159, 160), 0f)
    }
}
