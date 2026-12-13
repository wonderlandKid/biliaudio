package com.wonderlandkid.biliaudio.data.impl

import java.io.IOException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 选线网络的真实行为单测：异常断开、提前收尾、采样失败、并发上限、取消。 */
class AudioLineProbeNetworkTest {

    private fun probe() = AudioLineProbe(OkHttpClient.Builder().build())

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            // 测试收尾中断属预期
        }
    }

    private fun TestHttpServer.fullAfter(path: String, bytes: Int, delayMs: Long) = route(path) { exchange ->
        sleepQuietly(delayMs)
        val payload = ByteArray(bytes) { (it % 251).toByte() }
        exchange.sendResponseHeaders(200, payload.size.toLong())
        exchange.responseBody.write(payload)
    }

    @Test
    fun `快速但异常断开的线路不能胜出`() = runBlocking {
        TestHttpServer().use { server ->
            // 声明 128 KiB，只发 16 KiB 就断开：速度算出来很高，但样本无效
            server.route("/abrupt") { exchange ->
                exchange.sendResponseHeaders(200, 128 * 1024)
                exchange.responseBody.write(ByteArray(16 * 1024))
                exchange.responseBody.flush()
            }
            server.full("/full", 128 * 1024)
            val abrupt = server.url("/abrupt", "127.0.0.1")
            val full = server.url("/full", "127.0.0.2")
            val ranked = probe().ranked(testAlbum(), testStreams(abrupt, listOf(full)))
            assertEquals(full, ranked.first().url)
        }
    }

    @Test
    fun `首条完整样本返回后提前结束其余测速`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, 1_000_000)
                val out = exchange.responseBody
                repeat(30) {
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
            // 完整样本在 400ms 才到：250ms 收尾窗口必须从收到样本那一刻开始计时
            server.fullAfter("/fast", 128 * 1024, 400)
            val slow = server.url("/slow", "127.0.0.1")
            val fast = server.url("/fast", "127.0.0.2")
            val started = System.nanoTime()
            val ranked = probe().ranked(testAlbum(), testStreams(slow, listOf(fast)))
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            // 最慢线路要 2 秒才超时；提前收尾应在数百毫秒内返回，且确实等过 250ms 窗口
            assertTrue("elapsedMs=$elapsedMs", elapsedMs in 500..1_500)
            assertEquals(fast, ranked.first().url)
        }
    }

    @Test
    fun `采样失败不会导致提前结束`() = runBlocking {
        TestHttpServer().use { server ->
            server.error("/error", 500)
            server.fullAfter("/delayed", 128 * 1024, 400)
            val error = server.url("/error", "127.0.0.1")
            val delayed = server.url("/delayed", "127.0.0.2")
            val ranked = probe().ranked(testAlbum(), testStreams(error, listOf(delayed)))
            // 失败样本返回 null，不能被当作“等待超时”提前收尾
            assertEquals(delayed, ranked.first().url)
        }
    }

    @Test
    fun `并发测速最多三条其余只作候补`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, 1_000_000)
                val out = exchange.responseBody
                repeat(30) {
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
            val urls = (1..5).map { server.url("/slow", "127.0.0.$it") }
            val started = System.nanoTime()
            val ranked = probe().ranked(testAlbum(), testStreams(urls.first(), urls.drop(1)))
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertEquals(5, ranked.size)
            // 只测 3 条，另外 2 条作为下载候补
            assertEquals(3, server.hits("/slow"))
            assertTrue("elapsedMs=$elapsedMs", elapsedMs < 3_000)
        }
    }

    @Test
    fun `取消测速会立即中断请求`() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/slow") { exchange ->
                exchange.sendResponseHeaders(200, 1_000_000)
                val out = exchange.responseBody
                repeat(30) {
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
            val slowA = server.url("/slow", "127.0.0.1")
            val slowB = server.url("/slow", "127.0.0.2")
            val job = launch {
                probe().ranked(testAlbum(), testStreams(slowA, listOf(slowB)))
            }
            delay(300)
            val started = System.nanoTime()
            job.cancelAndJoin()
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertTrue("cancel took ${elapsedMs}ms", elapsedMs < 1_000)
        }
    }
}
