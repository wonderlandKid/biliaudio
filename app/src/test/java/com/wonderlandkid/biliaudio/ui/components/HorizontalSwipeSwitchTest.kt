package com.wonderlandkid.biliaudio.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HorizontalSwipeSwitchTest {
    @Test
    fun `swipe switches on distance or fling in matching direction`() {
        assertEquals(
            HorizontalSwipeDirection.Next,
            horizontalSwipeDirection(totalDx = -60f, velocityX = 0f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
        assertEquals(
            HorizontalSwipeDirection.Previous,
            horizontalSwipeDirection(totalDx = 60f, velocityX = 0f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
        assertEquals(
            HorizontalSwipeDirection.Next,
            horizontalSwipeDirection(totalDx = -20f, velocityX = -500f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
        assertEquals(
            HorizontalSwipeDirection.Previous,
            horizontalSwipeDirection(totalDx = 20f, velocityX = 500f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
    }

    @Test
    fun `short slow drag stays a click or vertical scroll`() {
        assertEquals(
            HorizontalSwipeDirection.None,
            horizontalSwipeDirection(totalDx = -20f, velocityX = 100f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
        assertEquals(
            HorizontalSwipeDirection.None,
            horizontalSwipeDirection(totalDx = 0f, velocityX = 0f, distanceThreshold = 48f, velocityThreshold = 400f),
        )
    }
}
