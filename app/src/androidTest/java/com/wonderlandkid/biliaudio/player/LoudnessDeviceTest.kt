package com.wonderlandkid.biliaudio.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.BiliAudioApp
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.player.loudness.*
import com.wonderlandkid.biliaudio.player.spectrum.SeekVisualization
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.*
import org.junit.Test

class LoudnessDeviceTest {
    @Test fun legacyDefaultsUpgradeOnceAndExplicitChoicesSurvive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("test-policy", android.content.Context.MODE_PRIVATE)
        try {
            prefs.edit().clear().putString("playlist", "TRACK").putString("other", "OFF")
                .putString("playlist:7", "TRACK").apply()
            val migrated = Options.read(prefs)
            assertEquals(Mode.SMART, migrated.playlist)
            assertEquals(Mode.OFF, migrated.other)
            assertEquals(Mode.TRACK, prefs.mode("playlist:7"))
            val manual = migrated.copy(playlist = Mode.TRACK, singles = Mode.OFF)
            manual.save(prefs)
            assertEquals(manual, Options.read(prefs))
        } finally {
            prefs.edit().clear().apply()
        }
    }

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun clippedPlaybackAccumulatesSeparateProfiles() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as BiliAudioApp
        val manager = app.container.normalization
        val file = File.createTempFile("gain", ".wav", app.cacheDir)
        val rate = 48000
        val bytes = rate * 6
        val wav = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
        wav.putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
        repeat(rate * 3) { i ->
            val level = if (i < rate) 3000 else 12000
            wav.putShort((level * sin(2 * PI * i * 1000 / rate)).toInt().toShort())
        }
        file.writeBytes(wav.array())
        val album = Album(998877, bvid = file.name, cid = 42, title = "Test", artist = "Test", coverUrl = "", durationMs = 3000)
        val songs = (0..1).map { i ->
            Song(album, Track(900L+i, "test$i", album.id, i, "test", i*1000L, (i+1)*1000L))
        }
        fun prepare(key: String, entries: List<Song> = songs) =
            manager.plans(entries, key, mapOf(album.id to songs.map { it.track.uid })).onEach { it.open(30280, true) }
        lateinit var player: ExoPlayer
        fun play(tickets: List<Ticket>) {
            instrumentation.runOnMainSync {
                player.setMediaItems(tickets.mapIndexed { i, ticket ->
                    MediaItem.Builder().setUri(Uri.fromFile(file)).setTag(ticket)
                        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(i*1000L).setEndPositionMs((i+1)*1000L).build()).build()
                })
                player.prepare()
                player.play()
            }
        }
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(app).setRenderersFactory(FlacInputBufferRenderersFactory(app, manager)).build()
            player.volume = 0f
        }
        try {
            val initial = prepare("other", songs.reversed()).reversed()
            assertTrue(initial.all { it.plan?.collect == true })
            play(initial)
            Thread.sleep(4200)
            assertTrue(initial.all { it.snapshot()?.measurement != null })
            val second = prepare("other", songs.reversed()).reversed()
            val values = second.map { it.plan?.measurement?.lufs }
            assertTrue("measured=$values status=${manager.output.value.toString()}", values.all { it != null })
            assertEquals(12.04, values[1]!! - values[0]!!, 0.3)
            val group = prepare("album:998877")
            initial.first().replay = group.first()
            assertEquals(Mode.TRACK, initial.first().strategy)
            assertEquals(Mode.GROUP, initial.first().forStream().strategy)
            assertNotNull(group.first().plan?.measurement)
            assertEquals(group.first().plan?.measurement, group.last().plan?.measurement)
            for (key in listOf("playlist:777", "custom:test")) {
                val mixed = prepare(key, songs + songs.last())
                assertEquals(listOf(Mode.GROUP, Mode.GROUP, Mode.TRACK), mixed.map { it.strategy })
                assertEquals(group.first().plan?.measurement, mixed.first().plan?.measurement)
                assertEquals(mixed.first().plan?.measurement, mixed[1].plan?.measurement)
                assertEquals(values.last(), mixed.last().plan?.measurement?.lufs)
            }
            val repeated = manager.Queue(songs + songs.last(), Mode.GROUP, Options()).tickets()
            repeated.forEach { it.open(30280, true) }
            val weighted = repeated.first().plan!!.measurement!!
            assertTrue(weighted.lufs > group.first().plan!!.measurement!!.lufs)
            assertTrue(repeated.all { it.plan?.measurement == weighted })

            // 同一分 P 升级后，先只补齐一首，不能与旧音质拼出整体增益。
            val profiles = LoudnessStore(File(app.filesDir, "loudness"))
            fun upgrade(song: Song) {
                val data = profiles.read(song.key("30280"))!!
                data.power.indices.forEach { data.power[it] *= 0.5f }
                profiles.save(song.key("30251"), data, profiles.generation)
            }
            val before = group.first().plan!!.measurement!!.lufs
            upgrade(songs.first())
            group.first().open(30251, false)
            assertNull(group.first().plan?.measurement)
            upgrade(songs.last())
            group.forEach { it.open(30251, false) }
            assertEquals(before - 3.01, group.first().plan!!.measurement!!.lufs, 0.01)
            assertEquals(group.first().plan?.measurement, group.last().plan?.measurement)

            val folder = File(app.cacheDir, file.name + ".profiles")
            try {
                val store = LoudnessStore(folder)
                val source = SeekVisualization.Source(Uri.fromFile(file), "test", "30280")
                val offline = OfflineAnalysis(app, app.container.seekVisualization, store) { false }
                runBlocking {
                    offline.decodeFile(
                        missing = songs.map { it to source },
                        epoch = 0,
                        parallel = false,
                        progress = {},
                        finished = { _, _ -> },
                    )
                }
                // 已有波形不需要等待后台扫描归还解码器。
                val waves = app.container.seekVisualization
                runBlocking {
                    waves.decoder.withLock {
                        withTimeout(2000) {
                            val cached = waves.load(songs.first().track, source)
                            assertTrue(cached.any { it > 0f })
                        }
                    }
                }
                for ((index, song) in songs.withIndex()) {
                    val result = measure(listOf(store.read(song.key(source.quality))!!))!!
                    assertEquals(values[index]!!, result.lufs, 0.1)
                    assertNull(store.read(song.key("30251")))
                }
            } finally {
                folder.deleteRecursively()
            }
            play(initial)
            Thread.sleep(1200)
            assertTrue(manager.output.value.toString(), manager.output.value?.reason == "active")
        } finally {
            instrumentation.runOnMainSync { player.release() }
            file.delete()
        }
    }
}
