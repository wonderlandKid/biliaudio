package com.wonderlandkid.biliaudio.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerQueueSwipeTest {
    @Test
    fun `upward distance or fling opens the queue`() {
        assertTrue(queueSwipeUp(totalDy = -60f, velocityY = 0f, distanceThreshold = 48f, velocityThreshold = 400f))
        assertTrue(queueSwipeUp(totalDy = -20f, velocityY = -500f, distanceThreshold = 48f, velocityThreshold = 400f))
    }

    @Test
    fun `downward and short slow drags stay out of the queue gesture`() {
        assertFalse(queueSwipeUp(totalDy = 60f, velocityY = 0f, distanceThreshold = 48f, velocityThreshold = 400f))
        assertFalse(queueSwipeUp(totalDy = -20f, velocityY = 100f, distanceThreshold = 48f, velocityThreshold = 400f))
        assertFalse(queueSwipeUp(totalDy = 20f, velocityY = -500f, distanceThreshold = 48f, velocityThreshold = 400f))
        assertFalse(queueSwipeUp(totalDy = 0f, velocityY = -500f, distanceThreshold = 48f, velocityThreshold = 400f))
    }

    @Test
    fun `top drag hotspot stays reserved for player collapse`() {
        assertFalse(queueSwipeStartAllowed(startY = 40f, minStartY = 136f))
        assertTrue(queueSwipeStartAllowed(startY = 160f, minStartY = 136f))
    }
}
