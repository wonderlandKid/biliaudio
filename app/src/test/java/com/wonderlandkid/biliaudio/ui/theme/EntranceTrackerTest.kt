package com.wonderlandkid.biliaudio.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntranceTrackerTest {
    @Test
    fun `each order plays once per tracker`() {
        val tracker = EntranceTracker()

        assertTrue(tracker.shouldPlay(0))
        assertFalse(tracker.shouldPlay(0))
        assertTrue(tracker.shouldPlay(1))
        assertFalse(tracker.shouldPlay(1))
    }

    @Test
    fun `new tracker replays orders for a new switch`() {
        assertTrue(EntranceTracker().shouldPlay(0))
        assertTrue(EntranceTracker().shouldPlay(0))
    }
}
