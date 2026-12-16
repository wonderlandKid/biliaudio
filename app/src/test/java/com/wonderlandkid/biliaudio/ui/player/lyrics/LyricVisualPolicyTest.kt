package com.wonderlandkid.biliaudio.ui.player.lyrics

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricVisualPolicyTest {
    @Test
    fun inactiveAlphaAdaptsToBackgroundBrightnessWithinReadableRange() {
        val dark = lyricInactiveAlpha(0.1f)
        val light = lyricInactiveAlpha(0.9f)

        assertEquals(0.38f, dark, 0f)
        assertEquals(0.45f, light, 0f)
        assertTrue(dark in 0.38f..0.45f)
        assertTrue(light in 0.38f..0.45f)
        assertTrue(light > dark)
    }

    @Test
    fun activeLineTranslationAndUnsungWordsKeepFixedEmphasis() {
        assertEquals(1f, lyricTextAlpha(0.45f, LYRIC_ACTIVE_ALPHA, 1f, 0f), 0f)
        assertEquals(0.78f, lyricTextAlpha(0.45f, LYRIC_ACTIVE_TRANSLATION_ALPHA, 1f, 0f), 0f)
        assertEquals(0.55f, lyricTextAlpha(0.45f, LYRIC_WORD_UNSUNG_ALPHA, 1f, 0f), 0f)
        // 手动浏览只抬非当前行，当前行保持自身层级。
        assertEquals(1f, lyricTextAlpha(0.45f, LYRIC_ACTIVE_ALPHA, 1f, 1f), 0f)
        assertEquals(0.78f, lyricTextAlpha(0.45f, LYRIC_ACTIVE_TRANSLATION_ALPHA, 1f, 1f), 0f)
    }

    @Test
    fun manualBrowsingLiftsInactiveLinesToAboutSeventyFivePercent() {
        assertEquals(0.75f, lyricTextAlpha(0.38f, 1f, 0f, 1f), 0.001f)
        assertEquals(0.75f, lyricTextAlpha(0.45f, 1f, 0f, 1f), 0.001f)
        assertEquals(0.6f, lyricTextAlpha(0.45f, 1f, 0f, 0.5f), 0.001f)
        assertEquals(0.45f, lyricTextAlpha(0.45f, 1f, 0f, 0f), 0.001f)
    }

    @Test
    fun softSweepGradientFollowsLayoutDirectionAndWrapsAtRunEdges() {
        val left = 10f
        val right = 130f
        val band = 16f

        val ltrStart = lyricSweepGradient(left, right, 0f, band, rightToLeft = false)
        assertEquals(left, ltrStart.fromX, 0f)
        assertEquals(left - band, ltrStart.toX, 0f)

        val ltrHalf = lyricSweepGradient(left, right, 0.5f, band, rightToLeft = false)
        assertEquals(16f, abs(ltrHalf.fromX - ltrHalf.toX), 0f)
        assertEquals(left + (right - left) / 2f, (ltrHalf.fromX + ltrHalf.toX) / 2f, 0f)
        assertTrue(ltrHalf.fromX > ltrHalf.toX)

        val ltrEnd = lyricSweepGradient(left, right, 1f, band, rightToLeft = false)
        assertEquals(right, ltrEnd.toX, 0f)

        val rtlStart = lyricSweepGradient(left, right, 0f, band, rightToLeft = true)
        assertEquals(right, rtlStart.fromX, 0f)
        val rtlQuarter = lyricSweepGradient(left, right, 0.25f, band, rightToLeft = true)
        assertEquals(16f, abs(rtlQuarter.fromX - rtlQuarter.toX), 0f)
        assertTrue(rtlQuarter.toX > rtlQuarter.fromX)
        assertTrue(rtlQuarter.fromX > (left + right) / 2f)

        val rtlEnd = lyricSweepGradient(left, right, 1f, band, rightToLeft = true)
        assertEquals(left, rtlEnd.toX, 0f)
    }

    @Test
    fun softSweepWidthStaysBetweenTwelveAndTwentyDp() {
        val minPx = 12f
        val maxPx = 20f

        assertEquals(16.08f, lyricSweepWidthPx(24f, minPx, maxPx), 0.001f)
        assertEquals(12f, lyricSweepWidthPx(10f, minPx, maxPx), 0f)
        assertEquals(20f, lyricSweepWidthPx(48f, minPx, maxPx), 0f)
    }
}
