package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsLockAlphaTest {
    @Test
    fun lockedOpacity_respectsSystemThresholdAndZero() {
        val expected = mapOf(0.8f to 0.799f, 0.05f to 0.049f, 0f to 0f)
        expected.forEach { (threshold, alpha) ->
            assertEquals(alpha, lockedAlphaForThreshold(threshold), 0.0001f)
        }
    }
}
