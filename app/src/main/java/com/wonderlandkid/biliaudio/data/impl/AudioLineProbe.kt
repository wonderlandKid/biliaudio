package com.wonderlandkid.biliaudio.data.impl

import android.os.SystemClock
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.util.Diag
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** 一条线路的小样本采样结果。日志只写主机名，不写带签名的完整地址。 */
internal data class LineScore(
    val url: String,
    val host: String?,
    val bytes: Long,
    /** 首个字节之后到采样结束的耗时；用于比较传输速度，不受建连延迟影响。 */
    val transferMs: Long,
    /** 从发起到收到首个字节的耗时。 */
    val firstByteMs: Long,
) {
    val bytesPerSecond: Long get() = if (transferMs <= 0L) bytes * 1000L else bytes * 1000L / transferMs
}

/** 备用线路候选与选择（纯逻辑，便于单测）。见 docs/OFFLINE_CACHE.md。 */
internal object AudioLineLogic {
    /**
     * 主地址 + 备用地址，按主机去重并保留原顺序。
     * 同一主机的不同签名地址是同一条 CDN 线路，不必重复测速。
     */
    fun candidates(primary: String, alternates: List<String>): List<String> {
        val ordered = (listOf(primary) + alternates).map { it.trim() }.filter { it.isNotEmpty() }
        return ordered.distinctBy { hostOf(it) ?: it }
    }

    fun hostOf(url: String): String? =
        runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() }

    /** 传输最快的一条；0 字节（连接失败或超时）不参与比较。 */
    fun fastest(scores: List<LineScore>): LineScore? =
        scores.filter { it.bytes > 0L }.maxByOrNull { it.bytesPerSecond }
}

/**
 * 缓存下载前对各 CDN 线路做一次小样本测速，选传输最快的一条。
 * 只用于离线缓存下载，不改变播放拉流；取消/失败回退主地址。
 */
internal class AudioLineProbe(client: OkHttpClient) {
    // 单独缩短超时，避免慢线路拖住缓存；连接池仍与正式下载共用。
    private val probeClient = client.newBuilder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    suspend fun choose(album: Album, streams: ResolvedStreams): String {
        val candidates = AudioLineLogic.candidates(streams.audioUrl, streams.alternateAudioUrls)
        if (candidates.size <= 1) return streams.audioUrl
        val scores = coroutineScope {
            candidates.map { url -> async(Dispatchers.IO) { sampleSafely(url, streams.headers) } }
                .awaitAll().filterNotNull()
        }
        if (scores.isEmpty()) {
            Diag.log(TAG, "line probe failed album=${album.id} cid=${album.cid} candidates=${candidates.size}")
            return streams.audioUrl
        }
        scores.forEach { score ->
            Diag.log(
                TAG,
                "line probe album=${album.id} cid=${album.cid} host=${score.host ?: "?"} " +
                    "bytes=${score.bytes} firstByteMs=${score.firstByteMs} transferMs=${score.transferMs} " +
                    "kbps=${score.bytesPerSecond / 1024}",
            )
        }
        val best = AudioLineLogic.fastest(scores)
        if (best == null) {
            Diag.log(TAG, "line probe no usable album=${album.id} cid=${album.cid}; use primary")
            return streams.audioUrl
        }
        Diag.log(
            TAG,
            "line choose album=${album.id} cid=${album.cid} host=${best.host ?: "?"} " +
                "kbps=${best.bytesPerSecond / 1024} candidates=${candidates.size}",
        )
        return best.url
    }

    private suspend fun sampleSafely(url: String, headers: Map<String, String>): LineScore? =
        try {
            sample(url, headers)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Diag.log(TAG, "line probe error host=${AudioLineLogic.hostOf(url) ?: "?"} type=${error.javaClass.simpleName}")
            null
        }

    private suspend fun sample(url: String, headers: Map<String, String>): LineScore? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-${SAMPLE_BYTES - 1}")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val call = probeClient.newCall(request)
        val started = SystemClock.elapsedRealtime()
        var firstByteAt = 0L
        var bytes = 0L
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val input = response.body.byteStream()
                val buffer = ByteArray(READ_BUFFER_BYTES)
                while (bytes < SAMPLE_BYTES) {
                    val read = try {
                        input.read(buffer)
                    } catch (_: IOException) {
                        break
                    }
                    if (read < 0) break
                    if (firstByteAt == 0L) firstByteAt = SystemClock.elapsedRealtime()
                    bytes += read
                }
            }
        } catch (_: IOException) {
            // 超时或连接失败：仍用已收到的字节数比较，0 字节视为不可用。
        } finally {
            call.cancel()
        }
        if (bytes <= 0L || firstByteAt == 0L) return@withContext null
        val finishedAt = SystemClock.elapsedRealtime()
        // 用“首字节 → 读完”的耗时算传输速度；中途卡住的线路会被超时拉低。
        val transferMs = (finishedAt - firstByteAt).coerceAtLeast(1L)
        LineScore(url, AudioLineLogic.hostOf(url), bytes, transferMs, (firstByteAt - started).coerceAtLeast(0L))
    }

    private companion object {
        private const val TAG = "AudioCache"
        private const val SAMPLE_BYTES = 128 * 1024
        private const val READ_BUFFER_BYTES = 16 * 1024
        private const val PROBE_TIMEOUT_MS = 2_000L
    }
}
