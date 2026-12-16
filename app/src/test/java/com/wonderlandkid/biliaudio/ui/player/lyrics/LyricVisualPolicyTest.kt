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
        assertTrue(light > dark)
    }

    @Test
    fun inactiveTranslationAlphaAdaptsToBackgroundBrightness() {
        assertEquals(0.42f, lyricInactiveTranslationAlpha(0.1f), 0f)
        assertEquals(0.48f, lyricInactiveTranslationAlpha(0.9f), 0f)
    }

    @Test
    fun activeLineUsesSixtyPercentUnsungAndNinetyTwoPercentTranslation() {
        assertEquals(1f, lyricTextAlpha(0.45f, LYRIC_ACTIVE_ALPHA, 1f, 0f), 0f)
        assertEquals(0.92f, lyricTextAlpha(0.48f, LYRIC_ACTIVE_TRANSLATION_ALPHA, 1f, 0f), 0f)
        assertEquals(0.60f, lyricTextAlpha(0.45f, LYRIC_WORD_UNSUNG_ALPHA, 1f, 0f), 0f)
        assertEquals(0.60f, lyricTextAlpha(0.38f, LYRIC_WORD_UNSUNG_ALPHA, 1f, 0f), 0f)
    }

    @Test
    fun manualBrowsingLiftsOtherLinesAroundSixtyTwoButKeepsCurrentUnsungAhead() {
        for (inactive in listOf(0.38f, 0.45f, 0.42f, 0.48f)) {
            val browsedOther = lyricTextAlpha(inactive, LYRIC_ACTIVE_ALPHA, 0f, 1f)
            assertEquals(0.62f, browsedOther, 0.001f)

            val currentUnsung = lyricTextAlpha(inactive, LYRIC_WORD_UNSUNG_ALPHA, 1f, 1f)
            assertTrue(currentUnsung > browsedOther)
            assertTrue(currentUnsung > lyricTextAlpha(inactive, LYRIC_ACTIVE_ALPHA, 0f, 0f))

            val currentTranslation = lyricTextAlpha(inactive, LYRIC_ACTIVE_TRANSLATION_ALPHA, 1f, 1f)
            assertEquals(0.92f, currentTranslation, 0f)

            val midOther = lyricTextAlpha(inactive, LYRIC_ACTIVE_ALPHA, 0f, 0.5f)
            val midCurrent = lyricTextAlpha(inactive, LYRIC_WORD_UNSUNG_ALPHA, 1f, 0.5f)
            assertTrue(midCurrent > midOther)
        }
        assertEquals(0.62f, lyricInactiveBrowsingAlpha(0.38f, 1f), 0.001f)
        assertEquals(0.62f, lyricInactiveBrowsingAlpha(0.45f, 1f), 0.001f)
    }

    @Test
    fun softSweepBandWidthAdaptsToWordWidthBetweenEighteenAndTwentyEightDp() {
        val minPx = 18f
        val maxPx = 28f

        assertEquals(18f, lyricSweepWidthPx(12f, minPx, maxPx), 0f)
        assertEquals(24f, lyricSweepWidthPx(48f, minPx, maxPx), 0f)
        assertEquals(28f, lyricSweepWidthPx(120f, minPx, maxPx), 0f)
        assertTrue(lyricSweepWidthPx(36f, minPx, maxPx) < lyricSweepWidthPx(52f, minPx, maxPx))
    }

    @Test
    fun sweepGradientStaysSymmetricAroundMovingFrontAndMirrorsForRtl() {
        val band = 24f
        val ltr = lyricSweepGradient(frontX = 100f, sweepWidthPx = band, rightToLeft = false)
        assertEquals(112f, ltr.fromX, 0f)
        assertEquals(88f, ltr.toX, 0f)
        assertEquals(band, abs(ltr.fromX - ltr.toX), 0f)
        assertEquals(100f, (ltr.fromX + ltr.toX) / 2f, 0f)

        val rtl = lyricSweepGradient(frontX = 100f, sweepWidthPx = band, rightToLeft = true)
        assertEquals(88f, rtl.fromX, 0f)
        assertEquals(112f, rtl.toX, 0f)
        assertEquals(ltr.fromX, rtl.toX, 0f)
        assertEquals(ltr.toX, rtl.fromX, 0f)

        assertEquals(100f, lyricSweepFront(0f, 200f, 0.5f), 0f)
    }

    @Test
    fun returnButtonAppearsOnlyWhenBrowsingAndCurrentLineLeavesViewport() {
        assertEquals(
            LyricReturnButtonState.Hidden,
            lyricReturnButtonState(10, browsing = false, firstVisibleIndex = 0, lastVisibleIndex = 4, currentVisible = false),
        )
        assertEquals(
            LyricReturnButtonState.Hidden,
            lyricReturnButtonState(-1, browsing = true, firstVisibleIndex = 0, lastVisibleIndex = 4, currentVisible = false),
        )
        assertEquals(
            LyricReturnButtonState.Hidden,
            lyricReturnButtonState(10, browsing = true, firstVisibleIndex = 8, lastVisibleIndex = 12, currentVisible = true),
        )
        assertEquals(
            LyricReturnButtonState.CurrentAbove,
            lyricReturnButtonState(10, browsing = true, firstVisibleIndex = 11, lastVisibleIndex = 15, currentVisible = false),
        )
        assertEquals(
            LyricReturnButtonState.CurrentBelow,
            lyricReturnButtonState(10, browsing = true, firstVisibleIndex = 5, lastVisibleIndex = 9, currentVisible = false),
        )
    }
}
