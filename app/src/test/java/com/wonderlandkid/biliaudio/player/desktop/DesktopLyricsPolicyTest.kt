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
    fun settingsPermissionAndScreenGateVisibility() {
        val blocked = listOf(
            input(enabled = false),
            input(permissionGranted = false),
            input(appInForeground = true),
            input(screenInteractive = false),
            input(keyguardLocked = true),
        )
        blocked.forEach { assertFalse(it.toString(), it.shouldShow) }
    }

    @Test
    fun paused_keepsOnlyAnExistingWindowOnTheSameTrack() {
        assertTrue(input(isPlaying = false, windowShowing = true, windowTrackId = 1L).shouldShow)
        assertFalse(input(isPlaying = false).shouldShow)
        assertFalse(input(isPlaying = false, windowShowing = true, windowTrackId = 2L).shouldShow)
    }

    @Test
    fun missingTrackOrCurrentLyrics_hides() {
        val missing = listOf(
            input(trackId = null, lyricTrackId = null),
            input(lyricTrackId = 2L),
            input(hasLine = false),
        )
        missing.forEach { assertFalse(it.toString(), it.shouldShow) }
    }

    @Test
    fun endedStoppedOrFailed_hidesEvenWithWindow() {
        assertFalse(input(ended = true, windowShowing = true, windowTrackId = 1L).shouldShow)
        assertFalse(input(stopped = true, windowShowing = true, windowTrackId = 1L).shouldShow)
        assertFalse(input(failed = true, windowShowing = true, windowTrackId = 1L).shouldShow)
    }

}
