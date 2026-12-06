package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopLyricsPositionTest {
    @Test
    fun defaultPosition_centersWithinInsetsAndKeepsBottomMargin() {
        val inset = DesktopLyricsBounds(20, 80, 1060, 1800)
        assertEquals(
            DesktopLyricsPoint(340, 1400),
            desktopLyricsPoint(inset, 400, 100, null, null, bottomMarginPx = 300),
        )
    }

    @Test
    fun savedFractions_mapOntoRotatedAreaAndClampAtEdges() {
        val landscape = DesktopLyricsBounds(20, 80, 1920, 1080)
        assertEquals(DesktopLyricsPoint(770, 80), desktopLyricsPoint(landscape, 400, 100, 0.5f, 0f, 300))
        assertEquals(DesktopLyricsPoint(1520, 980), desktopLyricsPoint(landscape, 400, 100, 1f, 1f, 300))
    }

    @Test
    fun oversizedLyrics_clampToAvailableTopLeft() {
        val inset = DesktopLyricsBounds(20, 80, 300, 400)
        assertEquals(DesktopLyricsPoint(20, 80), desktopLyricsPoint(inset, 500, 600, 0.8f, 0.9f, 100))
    }

    @Test
    fun palette_chooseAvailableSideAndClampHorizontallyWithoutMovingLyrics() {
        val inset = DesktopLyricsBounds(20, 80, 1060, 1800)
        val centered = DesktopLyricsBounds(400, 800, 600, 900)
        val bottomLeft = DesktopLyricsBounds(20, 1700, 60, 1800)

        assertEquals(DesktopLyricsPoint(430, 908), desktopLyricsPalettePoint(inset, centered, 140, 70, 8))
        assertEquals(DesktopLyricsPoint(20, 1622), desktopLyricsPalettePoint(inset, bottomLeft, 140, 70, 8))
    }

    @Test
    fun palette_hideWhenNeitherSideFits() {
        val available = DesktopLyricsBounds(0, 0, 500, 300)
        val lyrics = DesktopLyricsBounds(20, 80, 400, 220)
        assertNull(desktopLyricsPalettePoint(available, lyrics, 140, 80, 8))
        assertNull(desktopLyricsPalettePoint(available, lyrics, 600, 50, 8))
    }

    @Test
    fun imeClamp_onlyMovesLyricsThatWouldOverlapKeyboard() {
        assertEquals(1400, desktopLyricsYWithIme(1400, 100, null))
        assertEquals(400, desktopLyricsYWithIme(400, 100, imeTopPx = 900))
        assertEquals(800, desktopLyricsYWithIme(900, 100, imeTopPx = 900))
        assertEquals(0, desktopLyricsYWithIme(900, 120, imeTopPx = 100))
    }
}
