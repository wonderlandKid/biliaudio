package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsLockAlphaTest {

    @Test
    fun defaultThreshold_isKeptStrictlyBelowSystemValue() {
        assertEquals(0.799f, lockedAlphaForThreshold(0.8f), 0.0001f)
    }

    @Test
    fun lowThreshold_zeroToPointOne_isNotRaisedToPointOne() {
        assertEquals(0f, lockedAlphaForThreshold(0f), 0.0001f)
        assertEquals(0f, lockedAlphaForThreshold(0.0005f), 0.0001f)
        assertEquals(0.049f, lockedAlphaForThreshold(0.05f), 0.0001f)
        assertEquals(0.099f, lockedAlphaForThreshold(0.1f), 0.0001f)
    }

    @Test
    fun invalidThreshold_fallsBackToSafeMinimum() {
        assertEquals(0f, lockedAlphaForThreshold(-1f), 0.0001f)
        assertEquals(0.999f, lockedAlphaForThreshold(1.5f), 0.0001f)
    }
}
