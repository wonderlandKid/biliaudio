package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.util.Diag
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 按测速排名依次尝试线路下载到临时文件。HTTP 失败、传输中断、连续低速窗口时换下一条，
 * 本地写入失败直接终止（换线路也解决不了存储问题）。取消时立即中断当前 Call。见 docs/OFFLINE_CACHE.md。
 */
internal class AudioDownloader(
    private val client: OkHttpClient,
    /** 低速滑动窗口长度；每个窗口统计一次最近传输速度。测试可缩短。 */
    private val lowSpeedWindowMs: Long = LOW_SPEED_WINDOW_MS,
    /** 连续多少个低速窗口才考虑换线。 */
    private val lowSpeedWindows: Int = LOW_SPEED_WINDOWS,
    private val lowSpeedBytesPerSecond: Long = LOW_SPEED_BYTES_PER_SECOND,
    /** 已下载达到该千分比后不再因低速换线，避免重下大部分文件。 */
    private val switchProgressPermille: Int = SWITCH_PROGRESS_PERMILLE,
) {
    data class Result(val host: String, val bytes: Long)

    suspend fun download(
        albumId: Long,
        cid: Long,
        candidates: List<LineCandidate>,
        headers: Map<String, String>,
        temp: File,
        onProgress: (Long, Long?) -> Unit,
    ): Result {
        require(candidates.isNotEmpty()) { "没有可用的音频线路" }
        var lastError: Throwable? = null
        candidates.take(MAX_ATTEMPTS).forEachIndexed { index, candidate ->
            val nextBest = candidates.drop(index + 1)
                .mapNotNull { it.bytesPerSecond }
                .maxOrNull()
                ?.takeIf { it > 0L }
            temp.delete()
            try {
                val result = transfer(albumId, cid, candidate, nextBest, headers, temp, onProgress)
                if (index > 0) {
                    Diag.log(TAG, "line switched album=$albumId cid=$cid host=${result.host} attempt=${index + 1}")
                }
                return result
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (local: LocalWriteException) {
                // 本地写入失败（空间不足/权限/文件损坏）换线路也没用，直接终止，避免浪费流量。
                Diag.log(TAG, "line abort album=$albumId cid=$cid host=${candidate.host ?: "?"} reason=local-write")
                throw local
            } catch (slow: LineTooSlow) {
                lastError = slow
                Diag.log(
                    TAG,
                    "line too slow album=$albumId cid=$cid host=${candidate.host ?: "?"} " +
                        "kibPerSec=${slow.observedBytesPerSecond / 1024} nextKibPerSec=${nextBest?.div(1024) ?: "?"}",
                )
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                lastError = error
                Diag.log(TAG, "line retry album=$albumId cid=$cid host=${candidate.host ?: "?"} " +
                    "reason=${error.javaClass.simpleName}")
            } catch (error: Exception) {
                coroutineContext.ensureActive()
                lastError = error
                Diag.log(TAG, "line retry album=$albumId cid=$cid host=${candidate.host ?: "?"} " +
                    "reason=${error.message ?: error.javaClass.simpleName}")
            }
            temp.delete()
        }
        throw lastError ?: IllegalStateException("音频下载失败")
    }

    private suspend fun transfer(
        albumId: Long,
        cid: Long,
        candidate: LineCandidate,
        nextBestBytesPerSecond: Long?,
        headers: Map<String, String>,
        temp: File,
        onProgress: (Long, Long?) -> Unit,
    ): Result = coroutineScope {
        val request = Request.Builder()
            .url(candidate.url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val call = client.newCall(request)
        val state = ProgressState()
        // 阻塞读期间由旁路协程监听取消，用户点取消后立即 cancel Call，不等网络超时。
        val cancelWatcher = launch {
            try {
                awaitCancellation()
            } finally {
                if (!state.finished) call.cancel()
            }
        }
        // 滑动窗口监测：线路先快后慢也能发现，连续低速窗口且备用线路明显更快才换线。
        val monitor = nextBestBytesPerSecond?.let { nextBest ->
            launch(Dispatchers.IO) {
                var slowWindows = 0
                var lastBytes = 0L
                var lastAt = System.nanoTime()
                while (isActive) {
                    delay(lowSpeedWindowMs)
                    if (state.finished) break
                    val now = System.nanoTime()
                    val elapsedMs = ((now - lastAt) / 1_000_000L).coerceAtLeast(1L)
                    val bytes = state.downloaded
                    // 用实际窗口时长，避免调度误差把速度算高。
                    val windowBps = (bytes - lastBytes) * 1000L / elapsedMs
                    lastBytes = bytes
                    lastAt = now
                    val total = state.total
                    val progressed = total != null && total > 0L &&
                        bytes * 1000L / total >= switchProgressPermille
                    // 备用线路本身也慢时不记录/不换线，避免用户网络整体慢时刷日志和反复重试。
                    if (nextBest >= lowSpeedBytesPerSecond && !progressed &&
                        windowBps < lowSpeedBytesPerSecond
                    ) {
                        slowWindows++
                        Diag.log(TAG, "line slow album=$albumId cid=$cid host=${candidate.host ?: "?"} " +
                            "windowKibPerSec=${windowBps / 1024} windows=$slowWindows")
                        if (slowWindows >= lowSpeedWindows && nextBest >= windowBps * 2) {
                            state.abort = LineTooSlow(windowBps)
                            call.cancel()
                            return@launch
                        }
                    } else {
                        slowWindows = 0
                    }
                }
            }
        }
        try {
            withContext(Dispatchers.IO) {
                downloadBody(albumId, cid, call, temp, onProgress, state)
            }
        } finally {
            state.finished = true
            monitor?.cancel()
            cancelWatcher.cancel()
            call.cancel()
        }
    }

    private suspend fun downloadBody(
        albumId: Long,
        cid: Long,
        call: Call,
        temp: File,
        onProgress: (Long, Long?) -> Unit,
        state: ProgressState,
    ): Result {
        val started = System.nanoTime()
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("音频下载失败：HTTP ${response.code}")
                val body = response.body
                val total = body.contentLength().takeIf { it > 0L }
                state.total = total
                val host = response.request.url.host
                val receivedAt = System.nanoTime()
                Diag.log(TAG, "start album=$albumId cid=$cid host=$host " +
                    "headersMs=${(receivedAt - started) / 1_000_000} bytes=$total")
                var downloaded = 0L
                var reported = false
                onProgress(0L, total)
                body.byteStream().use { input ->
                    val output = try {
                        temp.outputStream()
                    } catch (error: IOException) {
                        throw LocalWriteException(error)
                    }
                    output.use { out ->
                        val buffer = ByteArray(TRANSFER_BUFFER_BYTES)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            try {
                                out.write(buffer, 0, read)
                            } catch (error: IOException) {
                                throw LocalWriteException(error)
                            }
                            downloaded += read
                            state.downloaded = downloaded
                            onProgress(downloaded, total)
                            val elapsedMs = (System.nanoTime() - receivedAt) / 1_000_000L
                            if (!reported && elapsedMs >= TRANSFER_LOG_INTERVAL_MS) {
                                reported = true
                                Diag.log(TAG, "transfer album=$albumId cid=$cid host=$host " +
                                    "bytes=$downloaded elapsedMs=$elapsedMs")
                            }
                        }
                    }
                }
                state.abort?.let { throw it }
                if (downloaded <= 0L) throw IOException("音频下载失败：文件为空")
                if (total != null && downloaded != total) {
                    throw IOException("音频下载不完整（$downloaded/$total 字节），请重试")
                }
                Result(host, downloaded)
            }
        } catch (error: IOException) {
            // 低速监测取消 Call 后，把被中断的读转换成明确的换线原因。
            state.abort?.let { throw it }
            throw error
        }
    }

    private class ProgressState {
        @Volatile var downloaded = 0L
        @Volatile var total: Long? = null
        @Volatile var abort: Throwable? = null
        @Volatile var finished = false
    }

    private class LineTooSlow(val observedBytesPerSecond: Long) : IOException("line too slow")

    private class LocalWriteException(cause: IOException) :
        IOException("缓存写入失败：${cause.message ?: "存储空间或文件权限异常"}", cause)

    private companion object {
        private const val TAG = "AudioCache"
        private const val MAX_ATTEMPTS = 3
        private const val TRANSFER_BUFFER_BYTES = 64 * 1024
        private const val TRANSFER_LOG_INTERVAL_MS = 10_000L
        private const val LOW_SPEED_WINDOW_MS = 5_000L
        private const val LOW_SPEED_WINDOWS = 2
        private const val LOW_SPEED_BYTES_PER_SECOND = 128L * 1024
        private const val SWITCH_PROGRESS_PERMILLE = 900
    }
}
