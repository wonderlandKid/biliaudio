package com.wonderlandkid.biliaudio.data.impl

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 下载失败/持续低速换线的真实网络行为单测。 */
class AudioDownloaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun downloader(lowSpeedGraceMs: Long = 10_000L) =
        AudioDownloader(OkHttpClient.Builder().build(), lowSpeedGraceMs = lowSpeedGraceMs)

    private fun temp(): File = folder.newFile("audio.part")

    @Test
    fun `首条线路 HTTP 失败后自动换下一条`() = runBlocking {
        TestHttpServer().use { server ->
            server.error("/bad", 500)
            server.full("/ok", 64 * 1024)
            val bad = server.url("/bad", "127.0.0.1")
            val ok = server.url("/ok", "127.0.0.2")
            val temp = temp()
            val result = downloader().download(
                1L, 2L,
                listOf(LineCandidate(bad, "127.0.0.1", 1_000), LineCandidate(ok, "127.0.0.2", 2_000)),
                emptyMap(), temp,
            ) { _, _ -> }
            assertEquals(64L * 1024, result.bytes)
            assertEquals("127.0.0.2", result.host)
            assertEquals(64L * 1024, temp.length())
        }
    }

    @Test
    fun `传输中途断开后自动换下一条`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/truncated") { exchange ->
                exchange.sendResponseHeaders(200, 64 * 1024)
                exchange.responseBody.write(ByteArray(1024))
            }
            server.full("/ok", 32 * 1024)
            val truncated = server.url("/truncated", "127.0.0.1")
            val ok = server.url("/ok", "127.0.0.2")
            val temp = temp()
            val result = downloader().download(
                1L, 2L,
                listOf(LineCandidate(truncated, "127.0.0.1", 1_000), LineCandidate(ok, "127.0.0.2", 2_000)),
                emptyMap(), temp,
            ) { _, _ -> }
            assertEquals(32L * 1024, result.bytes)
            assertEquals("127.0.0.2", result.host)
            assertEquals(32L * 1024, temp.length())
        }
    }

    @Test
    fun `全部线路失败时抛出最后一次错误`() = runBlocking {
        TestHttpServer().use { server ->
            server.error("/bad1", 500)
            server.error("/bad2", 502)
            val first = server.url("/bad1", "127.0.0.1")
            val second = server.url("/bad2", "127.0.0.2")
            try {
                downloader().download(
                    1L, 2L,
                    listOf(LineCandidate(first, "127.0.0.1", 1_000), LineCandidate(second, "127.0.0.2", 2_000)),
                    emptyMap(), temp(),
                ) { _, _ -> }
                fail("应该抛出异常")
            } catch (error: IOException) {
                assertTrue("message=${error.message}", error.message.orEmpty().contains("HTTP 502"))
            }
        }
    }

    @Test
    fun `持续低速且备用线路明显更快时自动换线`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, 1_000_000)
                val out = exchange.responseBody
                repeat(50) {
                    try {
                        out.write(ByteArray(1024))
                        out.flush()
                        Thread.sleep(100)
                    } catch (_: IOException) {
                        return@route
                    } catch (_: InterruptedException) {
                        return@route
                    }
                }
            }
            server.full("/fast", 32 * 1024)
            val slow = server.url("/slow", "127.0.0.1")
            val fast = server.url("/fast", "127.0.0.2")
            val result = downloader(lowSpeedGraceMs = 300L).download(
                1L, 2L,
                listOf(LineCandidate(slow, "127.0.0.1", 1_000), LineCandidate(fast, "127.0.0.2", 1_000_000)),
                emptyMap(), temp(),
            ) { _, _ -> }
            assertEquals("127.0.0.2", result.host)
            assertEquals(32L * 1024, result.bytes)
        }
    }
}
