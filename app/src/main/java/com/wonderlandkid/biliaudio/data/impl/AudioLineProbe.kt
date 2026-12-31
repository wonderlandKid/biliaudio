package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.util.Diag
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/** 缓存下载的一条候选线路。 */
internal data class LineCandidate(
    val url: String,
    val host: String?,
    /** 测速得到的传输速度；null = 未完成采样，只作为下载失败后的候补。 */
    val bytesPerSecond: Long? = null,
)

/** 一条线路的小样本采样结果。日志只写主机名，不写带签名的完整地址。 */
internal data class LineScore(
    val url: String,
    val host: String?,
    val bytes: Long,
    /** 首个字节之后到采样结束的耗时；不含建连与首字节延迟。 */
    val transferMs: Long,
    val firstByteMs: Long,
    /** 是否完整读满采样字节。 */
    val complete: Boolean,
    /** 有效样本：完整样本，或确实撞到测速截止时间的部分样本；异常断开为 false。 */
    val valid: Boolean,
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

    /**
     * 完整读满采样的线路优先；都不完整时才比较有效部分样本。
     * 中途断开/异常结束的样本不参与排名，避免“快但只收到首包”的线路胜出。
     */
    fun ranked(scores: List<LineScore>): List<LineScore> {
        val valid = scores.filter { it.valid && it.bytes > 0L }
        val complete = valid.filter { it.complete }
        return (if (complete.isNotEmpty()) complete else valid).sortedByDescending { it.bytesPerSecond }
    }

    /** 排名结果 + 未测到/异常线路的候补顺序（保持原候选顺序），供下载失败换线。 */
    fun ordered(scores: List<LineScore>, candidates: List<String>): List<LineCandidate> {
        val ranked = ranked(scores)
        val rankedUrls = ranked.mapTo(mutableSetOf()) { it.url }
        return ranked.map { LineCandidate(it.url, it.host, it.bytesPerSecond) } +
            candidates.filterNot { it in rankedUrls }.map { LineCandidate(it, hostOf(it)) }
    }
}

/**
 * 缓存下载前对各 CDN 线路做一次小样本测速，返回按下载优先级排序的候选。
 * 只用于离线缓存下载，不改变播放拉流；首条完整样本返回后短暂等待其余线路再收尾。
 */
internal class AudioLineProbe(client: OkHttpClient) {
    // 单独缩短超时，避免慢线路拖住缓存；连接池仍与正式下载共用。
    private val probeClient = client.newBuilder()
        .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    suspend fun ranked(album: Album, streams: ResolvedStreams): List<LineCandidate> {
        val candidates = AudioLineLogic.candidates(streams.audioUrl, streams.alternateAudioUrls)
        if (candidates.size <= 1) return candidates.map { LineCandidate(it, AudioLineLogic.hostOf(it)) }
        // 最多同时测 3 条，其余只作下载失败后的候补，控制额外流量和连接数。
        val targets = candidates.take(MAX_PARALLEL_PROBES)
        val scores = collect(targets, streams.headers)
        scores.forEach { score ->
            Diag.log(
                TAG,
                "line probe album=${album.id} cid=${album.cid} host=${score.host ?: "?"} " +
                    "bytes=${score.bytes} firstByteMs=${score.firstByteMs} transferMs=${score.transferMs} " +
                    "kibPerSec=${score.bytesPerSecond / 1024} complete=${score.complete} valid=${score.valid}",
            )
        }
        val lines = AudioLineLogic.ordered(scores, candidates)
        val best = lines.firstOrNull()
        Diag.log(
            TAG,
            "line choose album=${album.id} cid=${album.cid} host=${best?.host ?: "?"} " +
                (best?.bytesPerSecond?.let { "kibPerSec=${it / 1024}" } ?: "fallback=true") +
                " candidates=${candidates.size} probed=${targets.size}",
        )
        return lines
    }

    suspend fun fastestBackup(lines: List<LineCandidate>, headers: Map<String, String>, file: AudioResume): LineScore? =
        collect(lines.map { it.url }, headers, file).filter { it.complete }.maxByOrNull { it.bytesPerSecond }

    /**
     * 并发采样。首条完整样本返回后再等 [EARLY_STOP_GRACE_MS]（从收到样本的那一刻开始计时），然后取消其余采样，
     * 避免多 P 专辑每个分 P 都被最慢线路拖到超时。
     */
    private suspend fun collect(targets: List<String>, headers: Map<String, String>, file: AudioResume? = null): List<LineScore> =
        coroutineScope {
            // 用非空包装区分“采样失败”和“等待收尾超时”，否则 null 会被当成超时提前结束。
            val channel = Channel<ProbeResult>(Channel.UNLIMITED)
            val calls = ConcurrentHashMap.newKeySet<Call>()
            val jobs = targets.map { url ->
                launch(Dispatchers.IO) { channel.send(ProbeResult(sampleSafely(url, headers, calls, file))) }
            }
            val scores = mutableListOf<LineScore>()
            try {
                var received = 0
                var stopAtMs = Long.MAX_VALUE
                while (received < targets.size) {
                    val deadline = stopAtMs
                    val result = if (deadline == Long.MAX_VALUE) {
                        channel.receive()
                    } else {
                        val now = System.nanoTime() / 1_000_000L
                        withTimeoutOrNull((deadline - now).coerceAtLeast(0L)) { channel.receive() } ?: break
                    }
                    received++
                    val score = result.score
                    if (score != null) {
                        scores += score
                        if (score.complete && stopAtMs == Long.MAX_VALUE) {
                            stopAtMs = System.nanoTime() / 1_000_000L + EARLY_STOP_GRACE_MS
                        }
                    }
                }
            } finally {
                // 先取消协程，再直接 cancel 仍在阻塞的 Call（提前收尾/用户取消都走这里）。
                jobs.forEach { it.cancel() }
                calls.forEach { it.cancel() }
            }
            scores
        }

    private class ProbeResult(val score: LineScore?)

    private suspend fun sampleSafely(
        url: String,
        headers: Map<String, String>,
        calls: MutableSet<Call>,
        file: AudioResume?,
    ): LineScore? =
        try {
            sample(url, headers, calls, file)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Diag.log(TAG, "line probe error host=${AudioLineLogic.hostOf(url) ?: "?"} type=${error.javaClass.simpleName}")
            null
        }

    private suspend fun sample(
        url: String,
        headers: Map<String, String>,
        calls: MutableSet<Call>,
        file: AudioResume?,
    ): LineScore? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=0-${SAMPLE_BYTES - 1}")
            .build()
        val call = probeClient.newCall(request)
        calls += call
        val started = System.nanoTime()
        var firstByteAt = 0L
        var bytes = 0L
        var complete = false
        var timedOut = false
        var broken = false
        try {
            call.execute().use { response ->
                if (!response.isSuccessful || file?.matches(response, 0, SAMPLE_BYTES - 1L) == false) {
                    broken = true
                    return@use
                }
                val input = response.body.byteStream()
                val buffer = ByteArray(READ_BUFFER_BYTES)
                while (bytes < SAMPLE_BYTES) {
                    val read = try {
                        input.read(buffer)
                    } catch (_: InterruptedIOException) {
                        timedOut = true
                        break
                    } catch (_: IOException) {
                        broken = true
                        break
                    }
                    if (read < 0) {
                        broken = true
                        break
                    }
                    if (firstByteAt == 0L) firstByteAt = System.nanoTime()
                    bytes += read
                }
                if (bytes >= SAMPLE_BYTES) complete = true
            }
        } catch (_: InterruptedIOException) {
            timedOut = true
        } catch (_: IOException) {
            broken = true
        } finally {
            calls -= call
            call.cancel()
        }
        coroutineContext.ensureActive()
        if (bytes <= 0L || firstByteAt == 0L) return@withContext null
        val finishedAt = System.nanoTime()
        LineScore(
            url = url,
            host = AudioLineLogic.hostOf(url),
            bytes = bytes,
            // 用“首字节 → 采样结束”的耗时算传输速度；中途卡住的线路会被超时拉低。
            transferMs = ((finishedAt - firstByteAt) / 1_000_000L).coerceAtLeast(1L),
            firstByteMs = ((firstByteAt - started) / 1_000_000L).coerceAtLeast(0L),
            complete = complete,
            valid = complete || (timedOut && !broken),
        )
    }

    private companion object {
        private const val TAG = "AudioCache"
        private const val SAMPLE_BYTES = 128 * 1024
        private const val READ_BUFFER_BYTES = 16 * 1024
        private const val PROBE_TIMEOUT_MS = 2_000L
        private const val EARLY_STOP_GRACE_MS = 250L
        private const val MAX_PARALLEL_PROBES = 3
    }
}
