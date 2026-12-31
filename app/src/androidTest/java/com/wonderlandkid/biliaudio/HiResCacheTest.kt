package com.wonderlandkid.biliaudio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import com.wonderlandkid.biliaudio.data.impl.standardFlac
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import android.content.ContextWrapper
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.impl.AudioCacheRepositoryImpl
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import okio.source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class HiResCacheTest {
    @Test
    fun convertsZeroRateMp4UsingFlacStreamInfo() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "zero-rate-").toFile()
        val probe = MediaExtractor()
        try {
            // MP4 的采样率为零，dfLa 内的 STREAMINFO 仍为 96 kHz。
            val bytes = instrumentation.context.assets.open("hires-fixture.m4a").use { it.readBytes() }
            val entry = bytes.toString(Charsets.ISO_8859_1).indexOf("fLaC")
            check(entry > 0)
            bytes.fill(0, entry + 28, entry + 32)
            val source = File(directory, "audio.part").apply { writeBytes(bytes) }
            val target = File(directory, "converted.flac")
            standardFlac(context, source, target) { _, _ -> }
            probe.setDataSource(target.path)
            val format = probe.getTrackFormat(0)
            assertEquals(48000, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            assertEquals(3_000_000L, format.getLong(MediaFormat.KEY_DURATION))
        } finally {
            probe.release()
            directory.deleteRecursively()
        }
    }

    @Test
    fun cancellingBlockedDownloadRemovesPartialFiles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "cancel-cache-").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = directory
        }
        val stalled = CompletableDeferred<Unit>()
        val resolver = object : MediaStreamResolver {
            override suspend fun resolve(
                album: Album,
                forceRefresh: Boolean,
                forceStandardQuality: Boolean,
            ) = ResolvedStreams(
                audioUrl = "https://example.invalid/stalled",
                audioQualityId = 30280,
                audioQualityLabel = "192K",
                expiresAtEpochMs = Long.MAX_VALUE,
                headers = emptyMap(),
            )

            override fun invalidate(albumId: Long) = Unit
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val call = chain.call()
            val source = object : Source {
                private var sent = false

                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (!sent) {
                        sent = true
                        val bytes = ByteArray(minOf(8192L, byteCount).toInt())
                        sink.write(bytes)
                        return bytes.size.toLong()
                    }
                    stalled.complete(Unit)
                    val deadline = System.nanoTime() + 10_000_000_000L
                    while (!call.isCanceled() && System.nanoTime() < deadline) Thread.sleep(20L)
                    throw IOException("fixture cancelled")
                }

                override fun timeout(): Timeout = Timeout.NONE
                override fun close() = Unit
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("fixture")
                .body(source.buffer().asResponseBody(contentLength = 32_768L))
                .build()
        }.build()
        val album = Album(id = 2, bvid = "BV1ye4y1W7mm", cid = 2255L, title = "Cancellation fixture", artist = "", coverUrl = "", durationMs = 1_000L)
        val cache = AudioCacheRepositoryImpl(isolated, resolver, client)
        val job = launch { cache.cache(album, emptyList()) }
        try {
            withTimeout(8_000L) {
                stalled.await()
                assertTrue(withTimeout(2_000L) { cache.listCached().isEmpty() })
                assertTrue(File(directory, "audio_cache").listFiles().orEmpty().any { it.name.endsWith(".part") && it.length() > 0L })
                job.cancelAndJoin()
                assertNull(cache.getCached(album))
                assertTrue(File(directory, "audio_cache").listFiles().orEmpty().isEmpty())
            }
        } finally {
            job.cancelAndJoin()
            directory.deleteRecursively()
        }
    }

    @Test
    fun upgradeKeepsOldCacheOnFailureAndPlaysTheExactFlacBytes() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "hires-").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getFilesDir() = directory
        }
        try {
            val sample = File(directory, "sample.m4a")
            val provided = InstrumentationRegistry.getArguments().getString("hires_sample")
            if (provided != null) {
                File(context.filesDir, provided).copyTo(sample)
            } else {
                instrumentation.context.assets.open("hires-fixture.m4a").use { input ->
                    sample.outputStream().use { input.copyTo(it) }
                }
            }

            val album = Album(id = 1, bvid = "BV1ye4y1W7mm", cid = 1234L, title = "Hi-Res fixture", artist = "", coverUrl = "", durationMs = 1_000L)
            var qualityId = 30280
            var status = 200
            val oldBytes = byteArrayOf(10, 20, 30)
            val resolver = object : MediaStreamResolver {
                override suspend fun resolve(
                    album: Album,
                    forceRefresh: Boolean,
                    forceStandardQuality: Boolean,
                ) = ResolvedStreams(
                    audioUrl = "https://example.invalid/audio",
                    audioQualityId = qualityId,
                    audioQualityLabel = StreamSelector.qualityLabel(qualityId),
                    expiresAtEpochMs = Long.MAX_VALUE,
                    headers = emptyMap(),
                )

                override fun invalidate(albumId: Long) = Unit
            }
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val body = if (status == 200 && qualityId == StreamSelector.HI_RES_ID) {
                    sample.source().buffer().asResponseBody(contentLength = sample.length())
                } else {
                    oldBytes.toResponseBody()
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("fixture")
                    .body(body)
                    .build()
            }.build()
            val cache = AudioCacheRepositoryImpl(isolated, resolver, client)
            val original = cache.cache(album, emptyList(), CacheQuality.LOSSLESS).single()
            assertEquals(30280, original.audioQualityId)
            assertTrue(File(original.filePath).readBytes().contentEquals(oldBytes))

            assertEquals(original, cache.cache(album, emptyList(), quality = CacheQuality.HI_RES).single())

            qualityId = StreamSelector.HI_RES_ID
            status = 503
            try {
                cache.cache(album, emptyList(), quality = CacheQuality.HI_RES)
                fail("Expected the upgrade download to fail")
            } catch (_: IllegalStateException) {
                assertEquals(original, cache.getCached(album))
                assertTrue(File(original.filePath).readBytes().contentEquals(oldBytes))
            }

            status = 200
            val upgraded = cache.cache(album, emptyList(), quality = CacheQuality.HI_RES).single()
            assertEquals(StreamSelector.HI_RES_ID, upgraded.audioQualityId)
            assertEquals(upgraded, cache.getCached(album))
            val stored = File(upgraded.filePath)
            assertTrue(stored.readBytes().contentEquals(sample.readBytes()))

            suspend fun verifyPlayback(seekMs: Long) = withContext(Dispatchers.Main) {
                val player = ExoPlayer.Builder(context).build()
                try {
                    var audioAdvancing = false
                    player.addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioPositionAdvancing(
                            eventTime: AnalyticsListener.EventTime,
                            playoutStartSystemTimeMs: Long,
                        ) {
                            audioAdvancing = true
                        }
                    })
                    player.setAudioAttributes(AudioAttributes.DEFAULT, false)
                    player.setMediaItem(MediaItem.fromUri(Uri.fromFile(stored)))
                    player.prepare()
                    player.seekTo(seekMs)
                    player.play()
                    withTimeout(15_000L) {
                        while (!audioAdvancing || player.currentPosition < seekMs + 100L) {
                            player.playerError?.let { throw it }
                            delay(50)
                        }
                    }
                    assertEquals(MimeTypes.AUDIO_FLAC, player.audioFormat?.sampleMimeType)
                } finally {
                    player.release()
                }
            }
            verifyPlayback(0)
            status = 503
            qualityId = 30280
            try {
                cache.cache(album, emptyList(), CacheQuality.LOSSLESS) {
                    if (it.converting && it.completed > 0) throw kotlinx.coroutines.CancellationException()
                }
                fail("Expected cancelled conversion")
            } catch (_: kotlinx.coroutines.CancellationException) {
                assertEquals(upgraded, cache.getCached(album))
                assertTrue(stored.readBytes().contentEquals(sample.readBytes()))
            }
            try {
                cache.cache(album, emptyList(), CacheQuality.LOSSLESS, expected = original)
                fail("Stale batch must not replace newer Hi-Res")
            } catch (_: IllegalStateException) {
                assertEquals(upgraded, cache.getCached(album))
            }
            val next = album.copy(id = 2, cid = 1235)
            status = 200
            val aac = cache.cache(next, emptyList(), CacheQuality.AAC).single()
            qualityId = StreamSelector.HI_RES_ID
            val started = CompletableDeferred<Unit>()
            val downloaded = CountDownLatch(1)
            val first = async {
                cache.cache(album, emptyList(), CacheQuality.LOSSLESS, expected = upgraded) {
                    if (it.converting && started.complete(Unit)) {
                        // 固定第一段在转码中，第二段必须能独立完成下载。
                        assertTrue(downloaded.await(8, TimeUnit.SECONDS))
                    }
                }.single()
            }
            withTimeout(8000) { started.await() }
            val second = cache.cache(next, emptyList(), CacheQuality.LOSSLESS, expected = aac) {
                if (!it.converting && it.completed == sample.length()) downloaded.countDown()
            }.single()
            val converted = first.await()
            assertEquals(converted.audioQualityId, second.audioQualityId)
            assertEquals(com.wonderlandkid.biliaudio.data.model.STANDARD_FLAC_ID, converted.audioQualityId)
            assertEquals(converted, cache.getCached(album))
            verifyPlayback(1000)
            val key = stored.nameWithoutExtension
            val pending = File(stored.parentFile, "$key.properties.part")
            pending.writeText("incomplete")
            assertTrue(stored.renameTo(File(stored.parentFile, "$key.rollback")))
            stored.writeBytes(oldBytes)
            cache.listCached()
            assertEquals(converted, cache.getCached(album))
            assertTrue(!pending.exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
