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

    @Test fun rollingScanRefillsBeforeSlowTrackFinishesAndDrainsOnFailure() = kotlinx.coroutines.runBlocking {
        val starts = listOf(0L, 200000L, 300000L, 900000L)
        assertEquals(listOf(2, 1, 1), splitTracks(starts) { it }.map { it.size })
        val pending = ArrayDeque(listOf(1, 2, 3, 4))
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val finished = mutableListOf<Int>()
        kotlinx.coroutines.withTimeout(3000) {
            rollingScan(2, { pending.removeFirstOrNull() }) { _, task ->
                if (task == 1) release.await()
                if (task == 3) release.complete(Unit)
                finished.add(task)
                task != 3
            }
        }
        assertEquals(listOf(2, 3, 1), finished)
        assertEquals(listOf(4), pending.toList())
    }

    @Test fun offlineTimestampRoundingDoesNotMaskDroppedAudio() {
        val pcm = Pcm(48000, 1, 2, false)
        val data = ByteBuffer.allocate(2048)
        fun decode(drop: Boolean): Meter {
            val meter = Meter(Slices(1000), offline = true)
            repeat(47) { block ->
                if (!drop || block != 21) {
                    val roundedUs = block * 1024L / 48 * 1000
                    meter.accept(data, 0, data.capacity(), roundedUs, pcm)
                }
            }
            return meter
        }
        val continuous = decode(false)
        assertTrue(continuous.alignedBlocks > 0)
        assertTrue(continuous.slices.complete)
        val gap = decode(true)
        assertEquals(1, gap.discontinuities)
        assertFalse(gap.slices.complete)
    }

    @Test fun scanPriorityMatchesExactSongAndPreservesQueueOrder() {
        val p = ScanPriority("1-20-hash", mapOf("4-1-" to 0, "1-2-" to 1), mapOf(1L to 0))
        assertEquals(listOf(-1, 0, 1, 2, Int.MAX_VALUE), listOf(
            p.rank("1-20-", 1), p.rank("4-1-", 4), p.rank("1-2-", 1),
            p.rank("1-3-", 1), p.rank("5-1-", 5)))
    }

    @Test fun segmentedAnalysisKeepsEnergyAndWaveformAcrossSampleRates() {
        for (rate in listOf(44100, 48000, 88200, 96000, 192000)) {
            val pcm = Pcm(rate, 1, 4, true)
            val data = ByteBuffer.allocate(rate * 4).order(ByteOrder.LITTLE_ENDIAN)
            repeat(rate) { data.putFloat((0.5 * sin(2*PI*1000*it/rate)).toFloat()) }
            val bins = com.wonderlandkid.biliaudio.player.spectrum.LoudnessBins(1_000_000)
            val meter = Meter(Slices(1000), bins)
            for (i in 0 until rate step 1024) {
                meter.accept(data, i*4, min(1024, rate-i)*4, i*1_000_000L/rate, pcm)
            }
            assertTrue(meter.slices.complete)
            assertEquals(0.5, meter.slices.peak.toDouble(), 0.005)
            assertEquals(-9.02, measure(listOf(meter.slices))!!.lufs, 0.15)
            assertTrue(bins.finish().all { it > 0f })
        }
    }

    @Test fun manualScanRespectsSourceSelectionAndKeepsPreferences() {
        for (enabled in listOf(false, true)) for (auto in listOf(false, true)) {
            val settings = Options(enabled = enabled, auto = auto)
            assertEquals(enabled && auto, settings.shouldScan(manual = false))
            assertTrue(settings.shouldScan(manual = true))
            assertFalse(settings.copy(local = false, cache = false).shouldScan(manual = true))
        }
        val length = 3_600_000_000L
        assertEquals(listOf(0, 50, 99), listOf(-1L, length / 2, length).map { filePercent(it, length) })
    }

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

    @Test fun actualAudioEndExcludesTailFromMeasurementAndSurvivesReload() {
        fun sample() = Slices(180000).apply { power.fill(0.5f, 0, 1785) }
        val valid = sample()
        assertEquals(15, valid.finishAtEof(1_488_000, 0))
        val store = LoudnessStore(temp.newFolder())
        val key = Key("test", valid.durationMs)
        assertTrue(store.save(key, valid, store.generation))
        val reference = Slices(178500).apply { power.fill(0.5f) }
        assertEquals(measure(listOf(reference)), measure(listOf(store.read(key)!!)))
        // 本地 AAC：元数据 177749 ms，实际解码至 177748751 µs，起始有一次时间戳跳变。
        fun rounded() = Slices(177749).apply { power.fill(0.5f, 1, power.lastIndex) }
        val local = rounded()
        assertEquals(1, local.finishAtEof(249, 1, discontinuities = 1))
        assertTrue(local.complete)
        assertEquals(0, rounded().apply { power[15] = Float.NaN }.finishAtEof(249, 1, discontinuities = 1))
        assertEquals(0, rounded().finishAtEof(249, 1_001, discontinuities = 1))
        assertEquals(0, sample().finishAtEof(1_488_000, 0, discontinuities = 1))
        assertEquals(0, sample().finishAtEof(1_488_000, 500_000))
        assertEquals(0, sample().apply { power[42] = Float.NaN }.finishAtEof(1_488_000, 0))
        assertEquals(0, sample().apply { power.fill(Float.NaN, 1600) }.finishAtEof(20_000_000, 0))
    }

    @Test fun onlyShortOfflineEdgesCanBePadded() {
        fun sample(seconds: Int, missing: Int) = Slices(seconds * 1000L).apply {
            power.fill(0.5f, 0, power.size - missing)
        }
        val valid = sample(180, 10)
        assertEquals(10, valid.padOfflineEdges())
        assertTrue(valid.complete)
        assertEquals(0f, valid.power.last(), 0f)
        assertEquals(0.5f, valid.power.first(), 0f)
        val shifted = sample(50, 1).apply { power[0] = Float.NaN }
        assertEquals(2, shifted.padOfflineEdges())
        assertTrue(shifted.complete)
        val late = sample(180, 0).apply { power.fill(Float.NaN, 0, 3) }
        for (invalid in listOf(late, sample(180, 11), sample(5, 1), sample(180, 2).apply { power[20] = Float.NaN })) {
            assertEquals(0, invalid.padOfflineEdges())
            assertFalse(invalid.complete)
        }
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
