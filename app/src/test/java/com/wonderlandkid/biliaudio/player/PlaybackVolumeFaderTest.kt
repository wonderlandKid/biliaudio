package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackVolumeFaderTest {

    @Test
    fun fadeIn_usesStepTimingAndSmoothstep() = runTest {
        val volumes = mutableListOf<Float>()
        var completed = 0
        val fader = PlaybackVolumeFader(
            scope = backgroundScope,
            applyVolume = { volumes += it },
            elapsedRealtime = { testScheduler.currentTime },
        )

        fader.fadeTo(1f, 240L) { completed++ }
        runCurrent()
        assertEquals(1, volumes.size)
        assertEquals(0f, volumes.last(), 0f)
        assertEquals(0, completed)

        advanceTimeBy(16L)
        runCurrent()
        val fraction = 16f / 240f
        val eased = fraction * fraction * (3f - 2f * fraction)
        assertEquals(eased, volumes.last(), 1e-6f)
        assertEquals(2, volumes.size)

        advanceTimeBy(224L)
        runCurrent()
        assertEquals(1f, fader.gain, 0f)
        assertEquals(1f, volumes.last(), 0f)
        assertEquals(1, completed)
    }

    @Test
    fun newFade_cancelsPreviousAndKeepsStepOvershootUntilTarget() = runTest {
        val volumes = mutableListOf<Float>()
        var firstCompleted = 0
        var secondCompleted = 0
        val fader = PlaybackVolumeFader(
            scope = backgroundScope,
            applyVolume = { volumes += it },
            elapsedRealtime = { testScheduler.currentTime },
        )

        fader.fadeTo(1f, 240L) { firstCompleted++ }
        runCurrent()
        advanceTimeBy(80L)
        runCurrent()
        val canceledAt = fader.gain
        assertTrue(canceledAt > 0f && canceledAt < 1f)

        fader.fadeTo(0f, 180L) { secondCompleted++ }
        runCurrent()
        assertEquals(canceledAt, fader.gain, 1e-6f)

        advanceTimeBy(191L)
        runCurrent()
        assertTrue(fader.gain > 0f)
        assertEquals(0, secondCompleted)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(0f, fader.gain, 0f)
        assertEquals(0f, volumes.last(), 0f)
        assertEquals(0, firstCompleted)
        assertEquals(1, secondCompleted)
    }

    @Test
    fun reset_cancelsFadeAndClearsPauseIntentImmediately() = runTest {
        val volumes = mutableListOf<Float>()
        val fader = PlaybackVolumeFader(
            scope = backgroundScope,
            applyVolume = { volumes += it },
            elapsedRealtime = { testScheduler.currentTime },
        )

        fader.markPauseRequested()
        fader.fadeTo(1f, 240L)
        runCurrent()
        advanceTimeBy(50L)
        runCurrent()
        fader.reset()

        assertFalse(fader.pauseRequested)
        assertEquals(0f, fader.gain, 0f)
        assertEquals(0f, volumes.last(), 0f)

        advanceTimeBy(300L)
        runCurrent()
        assertEquals(0f, fader.gain, 0f)
        assertEquals(0f, volumes.last(), 0f)
    }
}
