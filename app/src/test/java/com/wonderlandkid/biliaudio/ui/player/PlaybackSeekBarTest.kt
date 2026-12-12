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
        assertEquals(1f, spectrumStep(0.2f, 1f, 8f), 0f)
        val first = spectrumStep(1f, 0f, 8f)
        org.junit.Assert.assertTrue(first > 0.9f && first < 1f)
        assertEquals(spectrumStep(1f, 0f, 16f), spectrumStep(first, 0f, 8f), 0.0001f)
        var value = 1f
        repeat(100) { value = spectrumStep(value, 0f, 8f) }
        assertEquals(0f, value, 0f)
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
    fun dragClampsAtLogicalEnds() {
        assertEquals(1f, seekFraction(-5f, 100, true), 0f)
        assertEquals(0f, seekFraction(105f, 100, true), 0f)
        assertEquals(0f, seekFraction(-5f, 100, false), 0f)
        assertEquals(1f, seekFraction(105f, 100, false), 0f)
        assertEquals(0f, seekFraction(0f, 0, true), 0f)
    }
}
