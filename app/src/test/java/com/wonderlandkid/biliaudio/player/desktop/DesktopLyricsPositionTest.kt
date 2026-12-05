package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsPositionTest {

    @Test
    fun defaultPosition_centersAndKeepsBottomMargin() {
        val point = desktopLyricsPoint(
            screenWidth = 1080,
            screenHeight = 1920,
            viewWidth = 400,
            viewHeight = 100,
            savedXFraction = null,
            savedYFraction = null,
            bottomMarginPx = 300,
        )

        assertEquals(340, point.x)
        assertEquals(1520, point.y)
    }

    @Test
    fun savedFractions_mapOntoNewScreenSize() {
        val point = desktopLyricsPoint(
            screenWidth = 1920,
            screenHeight = 1080,
            viewWidth = 400,
            viewHeight = 100,
            savedXFraction = 0.5f,
            savedYFraction = 0f,
            bottomMarginPx = 300,
        )

        assertEquals(760, point.x)
        assertEquals(0, point.y)
    }

    @Test
    fun savedPosition_isClampedToVisibleRange() {
        val point = desktopLyricsPoint(
            screenWidth = 600,
            screenHeight = 800,
            viewWidth = 500,
            viewHeight = 200,
            savedXFraction = 1f,
            savedYFraction = 1f,
            bottomMarginPx = 300,
        )

        assertEquals(100, point.x)
        assertEquals(600, point.y)
    }

    @Test
    fun oversizedView_clampsToZero() {
        val point = desktopLyricsPoint(
            screenWidth = 300,
            screenHeight = 400,
            viewWidth = 500,
            viewHeight = 600,
            savedXFraction = 0.8f,
            savedYFraction = 0.9f,
            bottomMarginPx = 100,
        )

        assertEquals(0, point.x)
        assertEquals(0, point.y)
    }

    @Test
    fun resetPosition_returnsToDefaultBottomCenter() {
        val point = desktopLyricsPoint(
            screenWidth = 1080,
            screenHeight = 1920,
            viewWidth = 600,
            viewHeight = 120,
            savedXFraction = null,
            savedYFraction = null,
            bottomMarginPx = 200,
        )

        assertEquals(240, point.x)
        assertEquals(1600, point.y)
    }
}
