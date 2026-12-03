package com.wonderlandkid.biliaudio.player

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationSkipVisibilityTest {
    @Test
    fun sequentialQueueHidesOnlyTheUnavailableDirection() {
        assertEquals(NotificationSkipVisibility(true, false), notificationSkipVisibility(0, 3, Player.REPEAT_MODE_OFF, false))
        assertEquals(NotificationSkipVisibility(false, false), notificationSkipVisibility(1, 3, Player.REPEAT_MODE_OFF, false))
        assertEquals(NotificationSkipVisibility(false, true), notificationSkipVisibility(2, 3, Player.REPEAT_MODE_OFF, false))
    }

    @Test
    fun sequentialSingleItemAndEmptyQueueHideBothDirections() {
        assertEquals(NotificationSkipVisibility(true, true), notificationSkipVisibility(0, 1, Player.REPEAT_MODE_OFF, false))
        assertEquals(NotificationSkipVisibility(true, true), notificationSkipVisibility(0, 0, Player.REPEAT_MODE_ALL, false))
    }

    @Test
    fun loopAndShuffleLeaveNavigationToMedia3() {
        assertEquals(NotificationSkipVisibility(false, false), notificationSkipVisibility(0, 3, Player.REPEAT_MODE_ALL, false))
        assertEquals(NotificationSkipVisibility(false, false), notificationSkipVisibility(2, 3, Player.REPEAT_MODE_ONE, false))
        assertEquals(NotificationSkipVisibility(false, false), notificationSkipVisibility(2, 3, Player.REPEAT_MODE_OFF, true))
    }
}
