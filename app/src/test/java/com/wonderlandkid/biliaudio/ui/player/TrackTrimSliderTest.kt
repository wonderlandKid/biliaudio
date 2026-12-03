package com.wonderlandkid.biliaudio.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTrimSliderTest {
    @Test
    fun reversingDirectionRequiresCrossingTheDetentMargin() {
        assertEquals(0, trackTrimDetent(0.60f, selected = 0))
        assertEquals(1, trackTrimDetent(0.64f, selected = 0))
        assertEquals(1, trackTrimDetent(0.40f, selected = 1))
        assertEquals(0, trackTrimDetent(0.36f, selected = 1))
    }

    @Test
    fun fastDragsCanCrossMultipleStepsAndStopAtTheEndpoints() {
        assertEquals(3, trackTrimDetent(4f, selected = -2))
        assertEquals(-3, trackTrimDetent(-4f, selected = 2))
    }
}
