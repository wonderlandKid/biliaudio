package com.wonderlandkid.biliaudio.data.impl

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** 选线/下载网络行为单测用的本地 HTTP 服务。 */
internal class TestHttpServer : AutoCloseable {
    private val executor = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress(0), 0)
    private val routes = ConcurrentHashMap<String, (HttpExchange) -> Unit>()
    private val hits = ConcurrentHashMap<String, AtomicInteger>()

    init {
        server.executor = executor
        server.createContext("/") { exchange ->
            hits.getOrPut(exchange.requestURI.path) { AtomicInteger() }.incrementAndGet()
            try {
                routes[exchange.requestURI.path]?.invoke(exchange)
                    ?: exchange.sendResponseHeaders(404, -1)
            } catch (_: IOException) {
                // 客户端提前断开属预期
            } finally {
                exchange.close()
            }
        }
        server.start()
    }

    fun route(path: String, handler: (HttpExchange) -> Unit) {
        routes[path] = handler
    }

    /** 完整 200 响应，用于“正常线路”。 */
    fun full(path: String, bytes: Int) = route(path) { exchange ->
        val payload = ByteArray(bytes) { (it % 251).toByte() }
        exchange.sendResponseHeaders(200, payload.size.toLong())
        exchange.responseBody.write(payload)
    }

    /** 明确失败的响应。 */
    fun error(path: String, code: Int) = route(path) { exchange ->
        exchange.sendResponseHeaders(code, -1)
    }

    /** 该路径被请求的次数，用于验证并发上限/不换线。 */
    fun hits(path: String): Int = hits[path]?.get() ?: 0

    /** 主机名不同但都指向本机：用于验证按主机去重/排序。 */
    fun url(path: String, host: String = "127.0.0.1"): String = "http://$host:${server.address.port}$path"

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }
}

internal fun testAlbum(): Album = Album(
    bvid = "BV1test",
    cid = 1,
    title = "测试专辑",
    artist = "测试艺术家",
    coverUrl = "",
    durationMs = 60_000,
)

internal fun testStreams(primary: String, alternates: List<String> = emptyList()): ResolvedStreams =
    ResolvedStreams(
        audioUrl = primary,
        audioQualityId = 30280,
        audioQualityLabel = "192K",
        expiresAtEpochMs = Long.MAX_VALUE,
        alternateAudioUrls = alternates,
    )
