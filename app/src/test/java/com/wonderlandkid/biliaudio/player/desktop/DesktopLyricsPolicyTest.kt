package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLyricsPolicyTest {

    private fun input(
        enabled: Boolean = true,
        permissionGranted: Boolean = true,
        appInForeground: Boolean = false,
        screenInteractive: Boolean = true,
        keyguardLocked: Boolean = false,
        trackId: Long? = 1L,
        isPlaying: Boolean = true,
        stopped: Boolean = false,
        ended: Boolean = false,
        failed: Boolean = false,
        lyricTrackId: Long? = 1L,
        hasLine: Boolean = true,
        windowShowing: Boolean = false,
        windowTrackId: Long? = null,
    ) = DesktopLyricsDisplayInput(
        enabled = enabled,
        permissionGranted = permissionGranted,
        appInForeground = appInForeground,
        screenInteractive = screenInteractive,
        keyguardLocked = keyguardLocked,
        trackId = trackId,
        isPlaying = isPlaying,
        playbackStopped = stopped,
        playbackEnded = ended,
        playbackFailed = failed,
        lyricTrackId = lyricTrackId,
        hasLine = hasLine,
        windowShowing = windowShowing,
        windowTrackId = windowTrackId,
    )

    @Test
    fun backgroundPlayingWithCurrentLine_shows() {
        assertTrue(input().shouldShow)
    }

    @Test
    fun foreground_hides() {
        assertFalse(input(appInForeground = true).shouldShow)
    }

    @Test
    fun noPermission_hides() {
        assertFalse(input(permissionGranted = false).shouldShow)
    }

    @Test
    fun disabled_hides() {
        assertFalse(input(enabled = false).shouldShow)
    }

    @Test
    fun keyguardOrScreenOff_hides() {
        assertFalse(input(keyguardLocked = true).shouldShow)
        assertFalse(input(screenInteractive = false).shouldShow)
    }

    @Test
    fun pausedVisibleSameTrack_keepsCurrentLine() {
        assertTrue(
            input(
                isPlaying = false,
                windowShowing = true,
                windowTrackId = 1L,
            ).shouldShow,
        )
    }

    @Test
    fun pausedWithoutWindow_staysHidden() {
        assertFalse(input(isPlaying = false).shouldShow)
    }

    @Test
    fun pausedWindowOnOtherTrack_hides() {
        assertFalse(
            input(
                trackId = 2L,
                lyricTrackId = 2L,
                isPlaying = false,
                windowShowing = true,
                windowTrackId = 1L,
            ).shouldShow,
        )
    }

    @Test
    fun lyricTrackMismatchOrNoLine_hides() {
        assertFalse(input(lyricTrackId = 2L).shouldShow)
        assertFalse(input(hasLine = false).shouldShow)
    }

    @Test
    fun endedStoppedOrFailed_hidesEvenWithWindow() {
        assertFalse(input(ended = true, windowShowing = true, windowTrackId = 1L).shouldShow)
        assertFalse(input(stopped = true, windowShowing = true, windowTrackId = 1L).shouldShow)
        assertFalse(input(failed = true, windowShowing = true, windowTrackId = 1L).shouldShow)
    }

    @Test
    fun noTrack_hides() {
        assertFalse(input(trackId = null, lyricTrackId = null).shouldShow)
    }
}
