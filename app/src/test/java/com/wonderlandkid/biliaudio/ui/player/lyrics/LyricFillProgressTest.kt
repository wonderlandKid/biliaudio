package com.wonderlandkid.biliaudio.ui.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricFillProgressTest {
    @Test
    fun fillsContinuouslyWithinOneTimedWord() {
        assertEquals(0f, lyricWordProgress(1_000, 2_000, 1_000), 0f)
        assertEquals(0.25f, lyricWordProgress(1_000, 2_000, 1_250), 0f)
        assertEquals(0.75f, lyricWordProgress(1_000, 2_000, 1_750), 0f)
        assertEquals(1f, lyricWordProgress(1_000, 2_000, 2_000), 0f)
    }

    @Test
    fun keepsThePreviousWordFilledThroughTheGap() {
        val inGap = 1_750L
        assertEquals(1f, lyricWordProgress(1_000, 1_500, inGap), 0f)
        assertEquals(0f, lyricWordProgress(2_000, 3_000, inGap), 0f)
    }

    @Test
    fun usesStartTimeForInstantaneousOrInvertedTimings() {
        assertEquals(0f, lyricWordProgress(1_000, 999, 999), 0f)
        assertEquals(1f, lyricWordProgress(1_000, 1_000, 1_000), 0f)
    }

    @Test
    fun onlyExactlyContiguousWordsShareTheMovingBand() {
        assertTrue(lyricSweepWordsAreContinuous(previousEndMs = 1_000, nextStartMs = 1_000))
        assertFalse(lyricSweepWordsAreContinuous(previousEndMs = 1_000, nextStartMs = 1_200))
        assertFalse(lyricSweepWordsAreContinuous(previousEndMs = 1_000, nextStartMs = 900))
    }
}
