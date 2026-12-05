package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsPositionTest {

    private val full = DesktopLyricsBounds(0, 0, 1080, 1920)

    @Test
    fun defaultPosition_centersAndKeepsBottomMargin() {
        val point = desktopLyricsPoint(
            available = full,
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
    fun savedFractions_mapOntoNewAvailableArea() {
        val landscape = DesktopLyricsBounds(0, 0, 1920, 1080)
        val point = desktopLyricsPoint(
            available = landscape,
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
    fun savedPosition_isClampedToAvailableArea() {
        val point = desktopLyricsPoint(
            available = DesktopLyricsBounds(0, 0, 600, 800),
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
    fun oversizedView_clampsToAvailableTopLeft() {
        val point = desktopLyricsPoint(
            available = DesktopLyricsBounds(20, 80, 300, 400),
            viewWidth = 500,
            viewHeight = 600,
            savedXFraction = 0.8f,
            savedYFraction = 0.9f,
            bottomMarginPx = 100,
        )

        assertEquals(20, point.x)
        assertEquals(80, point.y)
    }

    @Test
    fun resetPosition_returnsToAvailableBottomCenter() {
        val point = desktopLyricsPoint(
            available = full,
            viewWidth = 600,
            viewHeight = 120,
            savedXFraction = null,
            savedYFraction = null,
            bottomMarginPx = 200,
        )

        assertEquals(240, point.x)
        assertEquals(1600, point.y)
    }

    @Test
    fun systemBarsAndCutout_shiftCenterAndBottomMargin() {
        val inset = DesktopLyricsBounds(20, 80, 1060, 1800)
        val point = desktopLyricsPoint(
            available = inset,
            viewWidth = 400,
            viewHeight = 100,
            savedXFraction = null,
            savedYFraction = null,
            bottomMarginPx = 300,
        )

        assertEquals(340, point.x)
        assertEquals(1400, point.y)
    }

    @Test
    fun savedFractionOne_staysFullyInsideCutoutAwareArea() {
        val inset = DesktopLyricsBounds(20, 80, 1060, 1800)
        val point = desktopLyricsPoint(
            available = inset,
            viewWidth = 400,
            viewHeight = 100,
            savedXFraction = 1f,
            savedYFraction = 1f,
            bottomMarginPx = 300,
        )

        assertEquals(660, point.x)
        assertEquals(1700, point.y)
    }
}
