package com.wonderlandkid.biliaudio.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.player.spectrum.LiveSpectrum
import com.wonderlandkid.biliaudio.player.spectrum.decodeWave
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SpectrumDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun withAudio(block: (Uri) -> Unit) {
        val file = File.createTempFile("wave", ".m4a", context.cacheDir)
        try {
            instrumentation.context.assets.open("hires-fixture.m4a").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            block(Uri.fromFile(file))
        } finally {
            file.delete()
        }
    }

    @Test fun decodedHiResSlice() = withAudio { uri ->
        val wave = runBlocking { decodeWave(context, uri, 500_000, 1_500_000) }
        assertTrue(wave.count { it > 0f } > wave.size / 2)
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun realPlaybackProducesSpectrum() = withAudio { uri ->
        lateinit var player: ExoPlayer
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(context)
                .setRenderersFactory(FlacInputBufferRenderersFactory(context)).build()
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.play()
        }
        try {
            runBlocking {
                withTimeout(8000) { LiveSpectrum.levels().first { it.max() > 0.1f } }
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    @Test fun localWavRespectsTrackBoundary() {
        val file = File.createTempFile("slices", ".wav", context.cacheDir)
        try {
            val rate = 16000
            val bytes = rate * 4
            val wav = java.nio.ByteBuffer.allocate(44 + bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            wav.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
            wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
            wav.putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
            repeat(rate) { wav.putShort(0) }
            repeat(rate) { wav.putShort(if (it % 2 == 0) 12000 else -12000) }
            file.writeBytes(wav.array())
            runBlocking {
                val uri = Uri.fromFile(file)
                val quiet = decodeWave(context, uri, 0, 1_000_000)
                val loud = decodeWave(context, uri, 1_000_000, 1_000_000)
                assertTrue(quiet.all { it == 0f })
                assertTrue(loud.count { it > 0.99f } > loud.size * 0.99)
            }
        } finally {
            file.delete()
        }
    }
}
