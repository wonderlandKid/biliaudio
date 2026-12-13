package com.wonderlandkid.biliaudio.player.loudness

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class LoudnessTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun outputLevelReadsOnlyRemainingSamplesAndThrottlesChanges() {
        val meter = OutputLevel(Pcm(8000, 2, 2, false))
        val data = ByteBuffer.allocate(4 + 8000 * 4).order(ByteOrder.LITTLE_ENDIAN)
        data.putInt(0)
        repeat(8000) { data.putShort(16384).putShort(-16384) }
        data.position(4)
        repeat(2) { assertNull(meter.accept(data, 0.5f)) }
        val first = meter.accept(data, 0.5f)!!
        assertEquals(-12.04, first.rmsDb, 0.01)
        assertEquals(first.rmsDb, first.peakDb, 0.01)
        assertEquals(4, data.position())
        repeat(14) { assertNull(meter.accept(data, 0f)) }
        assertEquals(Double.NEGATIVE_INFINITY, meter.accept(data, 0f)!!.rmsDb, 0.0)
    }

    private fun tone(rate: Int, amplitude: Double, start: Int = 0, seconds: Int = 1): Slices {
        val pcm = Pcm(rate, 2, 4, true)
        val data = ByteBuffer.allocate(rate * 8).order(ByteOrder.LITTLE_ENDIAN)
        repeat(rate) { i ->
            val sample = (amplitude * sin(2*PI*1000*i/rate)).toFloat()
            data.putFloat(sample).putFloat(sample)
        }
        return Slices(seconds * 1000L).also {
            Meter(it).accept(data, 0, data.capacity(), start*1_000_000L, pcm)
        }
    }

    @Test fun peakLimitAndBoostCanOnlyReduceTheRequestedGain() {
        val quiet = Measurement(-28.0, 0.5)
        assertEquals(3.02, quiet.gain(-16, peakLimit = -3), 0.01)
        assertEquals(0.0, quiet.gain(-16, maxBoost = 0), 0.001)
        assertEquals(-6.0, Measurement(-10.0, 0.9).gain(-16, maxBoost = 0), 0.001)
    }

    @Test fun partialCoverageNeverRoundsToComplete() {
        val slices = Slices(10100)
        assertEquals(0, coverage(null))
        slices.power.fill(1f)
        slices.power[0] = Float.NaN
        assertEquals(99, coverage(slices))
        slices.power[0] = 0f
        assertEquals(100, coverage(slices))
    }

    @Test fun stereoReferenceAndRelativeGate() {
        for (rate in listOf(44100, 48000, 96000)) {
            val loud = tone(rate, 0.1)
            val result = measure(listOf(loud, tone(rate, 0.001), tone(rate, 0.0)))!!
            assertEquals(-20.0, result.lufs, 0.15)
            assertEquals(0.1, result.peak, 0.005)
            assertEquals(4.0, result.gain(-16), 0.15)
        }
    }

    @Test fun gapsReplaysAndClear() {
        val store = LoudnessStore(temp.root)
        val key = Key("sample", 2000)
        val first = tone(48000, 0.1, seconds = 2)
        assertFalse(store.save(key, first, 0))
        assertFalse(store.save(key, first, 0))
        assertNull(measure(listOf(store.read(key)!!)))
        assertTrue(store.save(key, tone(48000, 0.1, start = 1, seconds = 2), 0))
        assertEquals(-20.0, measure(listOf(store.read(key)!!))!!.lufs, 0.15)
        store.clear()
        assertFalse(store.save(key, first, 0))
        assertNull(store.read(key))
    }

    @Test fun boostRespectsPeak() {
        assertEquals(12.0, Measurement(-40.0, 0.01).gain(-16), 0.001)
        assertEquals(-1.0, Measurement(-21.0, 1.0).gain(-16, 3), 0.001)
        assertEquals(3.0, Measurement(-21.0, 0.1).gain(-16, maxBoost = 3), 0.001)
        assertEquals(0.0, measure(listOf(tone(48000, 0.0)))!!.gain(-16), 0.0)
    }

    @Test fun scaleNeverMutatesInputOrWraps() {
        for (bytes in 1..4) {
            val pcm = Pcm(48000, 1, bytes, false)
            val input = ByteBuffer.allocate(2 * bytes).order(ByteOrder.LITTLE_ENDIAN)
            input.put(bytes - 1, if (bytes == 1) -1 else 127)
            val output = ByteBuffer.allocate(2 * bytes).order(ByteOrder.LITTLE_ENDIAN)
            scalePcm(input.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN), output, pcm, 3.0)
            assertEquals(0, input.position())
            assertEquals(input.get(bytes - 1), output.get(bytes - 1))
        }
    }
}
