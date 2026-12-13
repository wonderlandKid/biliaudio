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

    /** 测试用 100ms 窗口，连续 2 个低速窗口即触发换线。 */
    private fun downloader() = AudioDownloader(
        OkHttpClient.Builder().build(),
        lowSpeedWindowMs = 100L,
        lowSpeedWindows = 2,
    )

    private fun temp(): File = folder.newFile("audio.part")

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            // 测试收尾中断属预期
        }
    }

    private fun slowRoute(server: TestHttpServer, path: String, total: Long = 1_000_000L) =
        server.route(path) { exchange ->
            exchange.sendResponseHeaders(200, total)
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
    fun `持续低速时自动换线`() = runBlocking {
        TestHttpServer().use { server ->
            slowRoute(server, "/slow")
            server.full("/fast", 32 * 1024)
            val slow = server.url("/slow", "127.0.0.1")
            val fast = server.url("/fast", "127.0.0.2")
            val result = downloader().download(
                1L, 2L,
                listOf(LineCandidate(slow, "127.0.0.1", 1_000), LineCandidate(fast, "127.0.0.2", 1_000_000)),
                emptyMap(), temp(),
            ) { _, _ -> }
            assertEquals("127.0.0.2", result.host)
            assertEquals(32L * 1024, result.bytes)
        }
    }

    @Test
    fun `线路先快后慢仍能换线`() = runBlocking {
        TestHttpServer().use { server ->
            // 先快速发 400 KiB，再降速到约 10 KiB/s
            server.route("/degrade") { exchange ->
                exchange.sendResponseHeaders(200, 1_000_000)
                val out = exchange.responseBody
                try {
                    out.write(ByteArray(400 * 1024))
                    out.flush()
                } catch (_: IOException) {
                    return@route
                }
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
            val degrade = server.url("/degrade", "127.0.0.1")
            val fast = server.url("/fast", "127.0.0.2")
            val started = System.nanoTime()
            val result = downloader().download(
                1L, 2L,
                listOf(LineCandidate(degrade, "127.0.0.1", 1_000), LineCandidate(fast, "127.0.0.2", 1_000_000)),
                emptyMap(), temp(),
            ) { _, _ -> }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertEquals("127.0.0.2", result.host)
            assertEquals(32L * 1024, result.bytes)
            assertTrue("elapsedMs=$elapsedMs", elapsedMs < 3_000)
        }
    }

    @Test
    fun `下载超过九成后即使低速也不换线`() = runBlocking {
        TestHttpServer().use { server ->
            val payload = ByteArray(100 * 1024) { (it % 251).toByte() }
            server.route("/bulk") { exchange ->
                exchange.sendResponseHeaders(200, payload.size.toLong())
                val out = exchange.responseBody
                try {
                    out.write(payload, 0, 95 * 1024)
                    out.flush()
                    sleepQuietly(600)
                    out.write(payload, 95 * 1024, 5 * 1024)
                } catch (_: IOException) {
                    // 客户端提前断开属预期
                }
            }
            server.full("/other", 32 * 1024)
            val bulk = server.url("/bulk", "127.0.0.1")
            val other = server.url("/other", "127.0.0.2")
            val result = downloader().download(
                1L, 2L,
                listOf(LineCandidate(bulk, "127.0.0.1", 1_000), LineCandidate(other, "127.0.0.2", 1_000_000)),
                emptyMap(), temp(),
            ) { _, _ -> }
            assertEquals("127.0.0.1", result.host)
            assertEquals(100L * 1024, result.bytes)
            assertEquals(0, server.hits("/other"))
        }
    }

    @Test
    fun `本地写入失败直接终止不换线`() = runBlocking {
        TestHttpServer().use { server ->
            server.full("/a", 64 * 1024)
            server.full("/b", 64 * 1024)
            val first = server.url("/a", "127.0.0.1")
            val second = server.url("/b", "127.0.0.2")
            // 目录不存在，temp.outputStream() 会抛本地 IO 异常
            val badTemp = File(folder.root, "no-such-dir/audio.part")
            try {
                downloader().download(
                    1L, 2L,
                    listOf(LineCandidate(first, "127.0.0.1", 1_000), LineCandidate(second, "127.0.0.2", 2_000)),
                    emptyMap(), badTemp,
                ) { _, _ -> }
                fail("应该抛出缓存写入失败")
            } catch (error: IOException) {
                assertTrue("message=${error.message}", error.message.orEmpty().contains("缓存写入失败"))
            }
            assertEquals(1, server.hits("/a"))
            assertEquals(0, server.hits("/b"))
        }
    }
}
