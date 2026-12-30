package com.wonderlandkid.biliaudio.player

import android.media.AudioDeviceInfo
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
    fun outputProfilesSeparateAnalogUsbAndWirelessDevices() {
        assertEquals(OutputType.Wired, outputType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertEquals(OutputType.Wired, outputType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(OutputType.Usb, outputType(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals(OutputType.Usb, outputType(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertEquals(OutputType.Bluetooth, outputType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(OutputType.Bluetooth, outputType(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals(OutputType.Speaker, outputType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals(OutputType.Other, outputType(AudioDeviceInfo.TYPE_HDMI))
    }

    @Test
    fun outputStepsOnlyAttenuate() {
        val gains = Trim.range.map { Trim(OutputType.Wired, it).gain }
        assertEquals(13, gains.size)
        assertEquals(0.501187f, gains.first(), 0.000001f)
        assertEquals(1f, gains.last())
        assertTrue(gains.zipWithNext().all { (a, b) -> a < b })
    }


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
