package com.wonderlandkid.biliaudio.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSeekBarTest {
    @Test fun seekRejectsOldPositionAndAcceptsPlaybackAdvance() {
        org.junit.Assert.assertFalse(seekAcknowledged(10000, 1000))
        org.junit.Assert.assertFalse(seekAcknowledged(1000, 10000))
        org.junit.Assert.assertTrue(seekAcknowledged(1000, 1000))
        org.junit.Assert.assertTrue(seekAcknowledged(1000, 1050))
    }

    @Test fun smoothLevelsAreFrameRateIndependentAndSettleAtZero() {
        val zero = floatArrayOf(0f)
        val peak = floatArrayOf(1f)
        val first = smoothFrame(zero, peak, 8f, 40f)
        org.junit.Assert.assertTrue(first[0] in 0.2f..0.4f)
        assertEquals(smoothFrame(zero, peak, 16f, 40f)[0], smoothFrame(first, peak, 8f, 40f)[0], 0.0001f)
        var value = peak
        repeat(48) { value = smoothFrame(value, zero, 8f, 40f) }
        assertEquals(0f, value[0], 0f)
    }

    @Test fun neighboringBandsPreserveSilenceAndSpreadPeaks() {
        org.junit.Assert.assertArrayEquals(floatArrayOf(.15f,.7f,.15f), softenBands(floatArrayOf(0f,1f,0f)), .0001f)
        org.junit.Assert.assertArrayEquals(FloatArray(64), softenBands(FloatArray(64)), 0f)
    }

    @Test fun intervalRejectsExtremeGaps() {
        assertEquals(46f, updateInterval(40f, 500f), .001f)
        assertEquals(38f, updateInterval(40f, 0f), .001f)
    }

    @Test
    fun spectrumIsStableAndBounded() {
        val bars = spectrumHeights(42, 160)
        org.junit.Assert.assertArrayEquals(bars, spectrumHeights(42, 160), 0f)
        org.junit.Assert.assertTrue(bars.size == 160 && bars.all { it in 0.18f..1f })
        org.junit.Assert.assertFalse(bars.contentEquals(spectrumHeights(43, 160)))
    }

    @Test
    fun mirroredTouchesSeekToSamePosition() {
        for (x in listOf(0f, 25f, 50f, 100f)) {
            assertEquals(x / 100, seekFraction(x, 100, false), 0f)
            assertEquals(x / 100, seekFraction(100 - x, 100, true), 0f)
        }
    }

    @Test
    fun playbackAndDragClampAtLogicalEnds() {
        assertEquals(0f, playbackFraction(100L, 0L), 0f)
        assertEquals(0f, playbackFraction(-10L, 100L), 0f)
        assertEquals(0.25f, playbackFraction(25L, 100L), 0f)
        assertEquals(1f, playbackFraction(110L, 100L), 0f)

        assertEquals(1f, seekFraction(-5f, 100, true), 0f)
        assertEquals(0f, seekFraction(105f, 100, true), 0f)
        assertEquals(0f, seekFraction(-5f, 100, false), 0f)
        assertEquals(1f, seekFraction(105f, 100, false), 0f)
        assertEquals(0f, seekFraction(0f, 0, true), 0f)
    }
}
