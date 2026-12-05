package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsMediaButtonTest {

    @Test
    fun closedWithPermission_enables() {
        assertEquals(
            DesktopLyricsMediaAction.ENABLE,
            desktopLyricsMediaAction(enabled = false, locked = false, permissionGranted = true),
        )
    }

    @Test
    fun closedWithoutPermission_opensSettings() {
        assertEquals(
            DesktopLyricsMediaAction.OPEN_SETTINGS,
            desktopLyricsMediaAction(enabled = false, locked = false, permissionGranted = false),
        )
    }

    @Test
    fun enabledUnlocked_disables() {
        assertEquals(
            DesktopLyricsMediaAction.DISABLE,
            desktopLyricsMediaAction(enabled = true, locked = false, permissionGranted = true),
        )
    }

    @Test
    fun enabledLocked_unlocks() {
        assertEquals(
            DesktopLyricsMediaAction.UNLOCK,
            desktopLyricsMediaAction(enabled = true, locked = true, permissionGranted = true),
        )
    }

    @Test
    fun permissionRevoked_neverTogglesFromMediaCard() {
        assertEquals(
            DesktopLyricsMediaAction.OPEN_SETTINGS,
            desktopLyricsMediaAction(enabled = true, locked = false, permissionGranted = false),
        )
        assertEquals(
            DesktopLyricsMediaAction.OPEN_SETTINGS,
            desktopLyricsMediaAction(enabled = true, locked = true, permissionGranted = false),
        )
    }

    @Test
    fun labels_matchActionSemantics() {
        assertEquals("开启桌面歌词", desktopLyricsMediaLabel(DesktopLyricsMediaAction.ENABLE))
        assertEquals("关闭桌面歌词", desktopLyricsMediaLabel(DesktopLyricsMediaAction.DISABLE))
        assertEquals("解锁桌面歌词", desktopLyricsMediaLabel(DesktopLyricsMediaAction.UNLOCK))
        assertEquals("桌面歌词设置", desktopLyricsMediaLabel(DesktopLyricsMediaAction.OPEN_SETTINGS))
    }

    @Test
    fun onlySystemMediaControllers_areAllowed() {
        org.junit.Assert.assertTrue(
            isDesktopLyricsControllerAllowed("com.android.systemui", isMediaNotificationController = false),
        )
        org.junit.Assert.assertTrue(
            isDesktopLyricsControllerAllowed("android", isMediaNotificationController = false),
        )
        org.junit.Assert.assertTrue(
            isDesktopLyricsControllerAllowed("com.wonderlandkid.biliaudio", isMediaNotificationController = true),
        )
        org.junit.Assert.assertFalse(
            isDesktopLyricsControllerAllowed("com.example.remote", isMediaNotificationController = false),
        )
    }

    @Test
    fun mediaButton_requiresApi26() {
        org.junit.Assert.assertFalse(desktopLyricsMediaSupported(25))
        org.junit.Assert.assertTrue(desktopLyricsMediaSupported(26))
        org.junit.Assert.assertTrue(desktopLyricsMediaSupported(36))
    }
}
