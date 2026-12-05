package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopLyricsScrollTest {
    @Test
    fun lineTiming_spreadsMotionBetweenTimestampsWithBriefEndpointHolds() {
        val scroll = DesktopLyricsScroll(1_000L, 5_000L, emptyList())
        assertFractions(scroll, 1_100L to 0f, 3_000L to 0.5f, 4_800L to 1f)
    }

    @Test
    fun wordTiming_followsWordWidthsAndPausesBetweenWords() {
        val scroll = DesktopLyricsScroll(
            1_000L,
            5_000L,
            listOf(
                DesktopLyricsScrollWord(1_200L, 2_000L, 0.25f),
                DesktopLyricsScrollWord(3_000L, 4_000L, 1f),
            ),
        )
        assertFractions(scroll, 1_100L to 0f, 1_600L to 0.125f, 2_800L to 0.25f, 3_500L to 0.625f, 4_500L to 1f)
    }

    @Test
    fun seekingRecomputesProgressAndZeroLengthRemainsFinite() {
        val scroll = DesktopLyricsScroll(1_000L, 3_000L, emptyList())
        assertFractions(scroll, 5_000L to 1f, 2_000L to 0.5f, 0L to 0f)
        assertFractions(DesktopLyricsScroll(1_000L, 1_000L, emptyList()), 1_000L to 0f, 1_001L to 1f)
    }

    private fun assertFractions(scroll: DesktopLyricsScroll, vararg expected: Pair<Long, Float>) {
        expected.forEach { (time, fraction) ->
            assertEquals("time=$time", fraction, scroll.fractionAt(time), 0.0001f)
        }
    }
}
