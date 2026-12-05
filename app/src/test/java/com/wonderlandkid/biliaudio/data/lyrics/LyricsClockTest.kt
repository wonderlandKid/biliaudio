package com.wonderlandkid.biliaudio.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsClockTest {

    private var now = 1_000L

    private fun clock() = LyricsClock(nowMs = { now })

    @Test
    fun playing_extrapolatesBetweenTicks() {
        val clock = clock()
        clock.anchor(positionMs = 500)

        now = 1_400

        assertEquals(900L, clock.effectiveTimeMs(500, isPlaying = true, delayMs = 0, durationMs = 10_000))
    }

    @Test
    fun playing_appliesOffsetAfterExtrapolation() {
        val clock = clock()
        clock.anchor(positionMs = 500)
        now = 1_400

        assertEquals(1_100L, clock.effectiveTimeMs(500, isPlaying = true, delayMs = 200, durationMs = 10_000))
    }

    @Test
    fun playing_clampsToKnownDuration() {
        val clock = clock()
        clock.anchor(positionMs = 9_800)
        now = 1_400

        assertEquals(10_000L, clock.effectiveTimeMs(9_800, isPlaying = true, delayMs = 0, durationMs = 10_000))
    }

    @Test
    fun paused_usesExactPositionWithoutExtrapolation() {
        val clock = clock()
        clock.anchor(positionMs = 500)
        now = 1_400

        assertEquals(500L, clock.effectiveTimeMs(500, isPlaying = false, delayMs = 0, durationMs = 10_000))
    }

    @Test
    fun paused_stillAppliesOffset() {
        val clock = clock()
        clock.anchor(positionMs = 500)

        assertEquals(300L, clock.effectiveTimeMs(500, isPlaying = false, delayMs = -200, durationMs = 10_000))
    }

    @Test
    fun anchor_resetsExtrapolationBaseline() {
        val clock = clock()
        clock.anchor(positionMs = 500)
        now = 1_900
        clock.anchor(positionMs = 1_400)
        now = 2_000

        assertEquals(1_500L, clock.effectiveTimeMs(1_400, isPlaying = true, delayMs = 0, durationMs = 10_000))
    }

    @Test
    fun playingWithoutAnchor_usesPosition() {
        val clock = clock()

        assertEquals(500L, clock.effectiveTimeMs(500, isPlaying = true, delayMs = 0, durationMs = 10_000))
    }

    @Test
    fun unknownDuration_onlyClampsLowerBound() {
        val clock = clock()
        clock.anchor(positionMs = 100)

        assertEquals(0L, clock.effectiveTimeMs(100, isPlaying = false, delayMs = -500, durationMs = 0))
    }
}
