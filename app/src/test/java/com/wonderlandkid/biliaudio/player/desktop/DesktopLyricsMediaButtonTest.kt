package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLyricsMediaButtonTest {

    @Test
    fun mediaActionAndLabel_cycleFromOffToVisibleToLocked() {
        val states = listOf(false to false, true to false, true to true, false to true)
        val granted = listOf(
            DesktopLyricsMediaAction.ENABLE to "开启桌面歌词",
            DesktopLyricsMediaAction.LOCK to "锁定桌面歌词",
            DesktopLyricsMediaAction.DISABLE to "关闭桌面歌词",
            DesktopLyricsMediaAction.ENABLE to "开启桌面歌词",
        )
        states.zip(granted).forEach { (state, expected) ->
            val (enabled, locked) = state
            val (action, label) = expected
            assertEquals(action, desktopLyricsMediaAction(enabled, locked, permissionGranted = true))
            assertEquals(label, desktopLyricsMediaLabel(action))
            assertEquals(
                DesktopLyricsMediaAction.OPEN_SETTINGS,
                desktopLyricsMediaAction(enabled, locked, permissionGranted = false),
            )
        }
        assertEquals("桌面歌词设置", desktopLyricsMediaLabel(DesktopLyricsMediaAction.OPEN_SETTINGS))
    }

    @Test
    fun onlySystemMediaControllers_areAllowed() {
        assertTrue(
            isDesktopLyricsControllerAllowed("com.android.systemui", isMediaNotificationController = false),
        )
        assertTrue(
            isDesktopLyricsControllerAllowed("android", isMediaNotificationController = false),
        )
        assertTrue(
            isDesktopLyricsControllerAllowed("com.wonderlandkid.biliaudio", isMediaNotificationController = true),
        )
        assertFalse(
            isDesktopLyricsControllerAllowed("com.example.remote", isMediaNotificationController = false),
        )
    }

    @Test
    fun mediaButton_requiresApi26() {
        assertFalse(desktopLyricsMediaSupported(25))
        assertTrue(desktopLyricsMediaSupported(26))
    }
}
