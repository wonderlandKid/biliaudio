package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLyricsLockPointTest {

    private val full = DesktopLyricsBounds(0, 0, 1080, 1920)

    @Test
    fun prefersRightSideOfLyrics() {
        val point = desktopLyricsLockPoint(full, 100, 100, 400, 120, 120, 16)!!
        assertEquals(516, point.x)
        assertEquals(100, point.y)
    }

    @Test
    fun fallsBackToLeftWhenRightIsOutside() {
        val point = desktopLyricsLockPoint(full, 900, 100, 160, 120, 120, 16)!!
        assertEquals(764, point.x)
        assertEquals(100, point.y)
    }

    @Test
    fun fallsBackBelowWhenNeitherSideFits() {
        val available = DesktopLyricsBounds(0, 0, 1080, 400)
        val point = desktopLyricsLockPoint(available, 20, 100, 1040, 120, 120, 16)!!
        assertEquals(20, point.x)
        assertEquals(236, point.y)
    }

    @Test
    fun hidesWhenLyricsFillTheAvailableArea() {
        val available = DesktopLyricsBounds(10, 20, 500, 600)
        val point = desktopLyricsLockPoint(available, 0, 0, 600, 700, 120, 16)
        assertEquals(null, point)
    }

    @Test
    fun clampsPerpendicularAxisAtEdgeWithoutOverlap() {
        val available = DesktopLyricsBounds(20, 80, 1060, 1800)
        val point = desktopLyricsLockPoint(available, 900, 1700, 160, 100, 120, 16)!!
        assertEquals(764, point.x)
        assertEquals(1680, point.y)
        assertTrue(point.x + 120 <= 900)
    }

    @Test
    fun hidesWhenLockDoesNotFitTheAvailableArea() {
        val available = DesktopLyricsBounds(0, 0, 100, 60)
        assertEquals(null, desktopLyricsLockPoint(available, 0, 0, 10, 10, 120, 8))
    }

    @Test
    fun hidesWhenAvailableWidthIsTooNarrow() {
        val available = DesktopLyricsBounds(0, 0, 100, 1000)
        assertEquals(null, desktopLyricsLockPoint(available, 0, 0, 10, 10, 120, 8))
    }

    @Test
    fun hidesWhenAvailableHeightIsTooLow() {
        val available = DesktopLyricsBounds(0, 0, 1000, 100)
        assertEquals(null, desktopLyricsLockPoint(available, 0, 0, 10, 10, 120, 8))
    }

    @Test
    fun neverOverlapsMainTextRect() {
        val available = DesktopLyricsBounds(20, 80, 1060, 1800)
        listOf(
            intArrayOf(100, 100, 400, 120),
            intArrayOf(900, 1700, 160, 100),
            intArrayOf(20, 80, 300, 100),
        ).forEach { (x, y, w, h) ->
            val point = desktopLyricsLockPoint(available, x, y, w, h, 120, 16) ?: return@forEach
            val overlapX = point.x < x + w && point.x + 120 > x
            val overlapY = point.y < y + h && point.y + 120 > y
            assertFalse("lock must not cover main text", overlapX && overlapY)
        }
    }
}
