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

    /** 测试用 100ms 窗口，连续 3 个低速窗口触发复测。 */
    private fun downloader() = AudioDownloader(
        OkHttpClient.Builder().build(),
        lowSpeedWindowMs = 100L,
    )

    @Test
    fun `每秒一百万字节即重置低速计数且备用线路至少快一半`() {
        val policy = SlowLinePolicy()
        val windows = listOf(0L, 999999L, 1000000L, 999999L, 0L, 800000L)
        assertEquals(listOf(false, false, false, false, false, true), windows.map(policy::shouldProbe))
        assertTrue(!policy.faster(800000, 1199999))
        assertTrue(policy.faster(800000, 1200000))
    }

    private fun temp(): File = folder.newFile("audio.part")

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            // 测试收尾中断属预期
        }
    }

    private val payload = ByteArray(1_000_000) { (it % 251).toByte() }

    private fun TestHttpServer.backup(path: String, data: ByteArray = payload) = route(path) { exchange ->
        val requested = exchange.requestHeaders.getFirst("Range").removePrefix("bytes=")
        val start = requested.substringBefore('-').toInt()
        val end = requested.substringAfter('-').toIntOrNull() ?: data.lastIndex
        exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${data.size}")
        exchange.sendResponseHeaders(206, (end - start + 1).toLong())
        exchange.responseBody.write(data, start, end - start + 1)
    }

    private fun TestHttpServer.lines(vararg paths: String) = paths.mapIndexed { index, path ->
        val host = "127.0.0.${index + 1}"
        LineCandidate(url(path, host), host)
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
    fun `持续低速或先快后慢时重测备用线路并校验接缝续传`() = runBlocking {
        for (prefix in listOf(1024, 400 * 1024)) TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.write(payload, 0, prefix)
                exchange.responseBody.flush()
                sleepQuietly(3000)
            }
            server.backup("/fast")
            val dest = folder.newFile("slow-$prefix")
            val progress = mutableListOf<Long>()
            val result = downloader().download(1, 2, server.lines("/slow", "/fast"), emptyMap(), dest) { bytes, _ ->
                progress += bytes
            }
            assertEquals("127.0.0.2", result.host)
            assertEquals(2, server.hits("/fast"))
            assertTrue(progress.zipWithNext().all { (a, b) -> b >= a })
            assertTrue(dest.readBytes().contentEquals(payload))
        }
    }

    @Test
    fun `传输中断后强标签走精确断点且拒绝错误区间`() = runBlocking {
        TestHttpServer().use { server ->
            val tag = "\"fixture-v1\""
            server.route("/start") { exchange ->
                exchange.responseHeaders.add("ETag", tag)
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.write(payload, 0, 90000)
            }
            for (path in listOf("/bad", "/ok")) server.route(path) { exchange ->
                if (exchange.requestHeaders.getFirst("Range") != "bytes=90000-" ||
                    exchange.requestHeaders.getFirst("If-Range") != tag) return@route
                exchange.responseHeaders.add("ETag", tag)
                val start = if (path == "/bad") 90001 else 90000
                exchange.responseHeaders.add("Content-Range", "bytes $start-999999/1000000")
                exchange.sendResponseHeaders(206, 910000)
                exchange.responseBody.write(payload, 90000, 910000)
            }
            val dest = temp()
            downloader().download(1, 2, server.lines("/start", "/bad", "/ok"), emptyMap(), dest) { _, _ -> }
            assertEquals(1, server.hits("/ok"))
            assertTrue(dest.readBytes().contentEquals(payload))
        }
    }

    @Test
    fun `无标签且接缝不符时保留断点改用下一条线路`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/start") { exchange ->
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.write(payload, 0, 90000)
            }
            server.backup("/wrong", ByteArray(payload.size))
            server.backup("/ok")
            val dest = temp()
            downloader().download(1, 2, server.lines("/start", "/wrong", "/ok"), emptyMap(), dest) { _, _ -> }
            assertEquals(1, server.hits("/ok"))
            assertTrue(dest.readBytes().contentEquals(payload))
        }
    }

    @Test
    fun `备用线路不支持续传时继续原下载`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.write(payload, 0, 1024)
                exchange.responseBody.flush()
                sleepQuietly(700)
                exchange.responseBody.write(payload, 1024, payload.size - 1024)
            }
            server.full("/no-range", payload.size)
            val dest = temp()
            val result = downloader().download(1, 2, server.lines("/slow", "/no-range"), emptyMap(), dest) { _, _ -> }
            assertTrue(server.hits("/no-range") > 0)
            assertEquals("127.0.0.1", result.host)
            assertTrue(dest.readBytes().contentEquals(payload))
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
