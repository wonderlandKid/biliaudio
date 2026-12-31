package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.player.loudness.Pcm
import com.wonderlandkid.biliaudio.player.spectrum.flacStreamInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlacPcmTest {
    @Test fun streamInfoAcceptsBothPlatformAndMedia3Headers() {
        val packed = (96000L shl 44) or (1L shl 41) or (23L shl 36)
        val raw = ByteBuffer.allocate(34).putLong(10, packed)
        val prefixed = ByteBuffer.allocate(48).putInt(0, 0x664c6143).putInt(4, 34).putLong(18, packed)
        assertEquals(packed, flacStreamInfo(raw))
        assertEquals(packed, flacStreamInfo(prefixed))
        assertEquals(null, flacStreamInfo(prefixed.putInt(4, 33)))
    }

    @Test fun stereoDecimationPreservesToneAndRejectsAliasAcrossChunks() {
        for (rate in listOf(88200, 96000, 192000)) {
            val pcm = Pcm(rate, 2, 4, true)
            val converter = FlacPcm(pcm)
            val frames = rate / 10
            val input = ByteBuffer.allocate(frames * pcm.stride).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames) {
                input.putFloat((0.5 * sin(2 * PI * it * 1000 / rate)).toFloat())
                input.putFloat((0.5 * sin(2 * PI * it * 30000 / rate)).toFloat())
            }
            val output = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (start in 0 until frames step 377) {
                output.put(converter.process(input, start * pcm.stride, minOf(377, frames - start) * pcm.stride))
            }
            output.put(converter.process(null))
            val hz = if (rate == 88200) 44100 else 48000
            assertEquals(hz / 10 * 4, output.position())
            for (i in 32 until hz / 10 - 32) {
                assertEquals(16384 * sin(2 * PI * i * 1000 / hz), output.getShort(i * 4).toDouble(), 3.0)
                assertTrue(abs(output.getShort(i * 4 + 2).toInt()) < 4)
            }
        }
    }
}
