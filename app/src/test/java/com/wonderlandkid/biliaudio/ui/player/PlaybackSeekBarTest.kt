package com.wonderlandkid.biliaudio.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSeekBarTest {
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
