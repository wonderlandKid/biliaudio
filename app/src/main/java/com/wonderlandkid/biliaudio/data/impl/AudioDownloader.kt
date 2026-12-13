package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.util.Diag
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 按测速排名依次尝试线路下载到临时文件。HTTP 失败、传输中断或持续低速时换下一条，
 * 最多换 [MAX_ATTEMPTS] - 1 次；取消时立即中断当前 Call。见 docs/OFFLINE_CACHE.md。
 */
internal class AudioDownloader(
    private val client: OkHttpClient,
    /** 开始判断低速前的观察时间；测试可缩短。 */
    private val lowSpeedGraceMs: Long = LOW_SPEED_GRACE_MS,
    private val lowSpeedBytesPerSecond: Long = LOW_SPEED_BYTES_PER_SECOND,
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
        // 阻塞读期间由旁路协程监听取消，用户点取消后立即 cancel Call，不等网络超时。
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                downloadBody(albumId, cid, call, nextBestBytesPerSecond, temp, onProgress)
            }
        } finally {
            watcher.cancel()
            call.cancel()
        }
    }

    private suspend fun downloadBody(
        albumId: Long,
        cid: Long,
        call: Call,
        nextBestBytesPerSecond: Long?,
        temp: File,
        onProgress: (Long, Long?) -> Unit,
    ): Result {
        val started = System.nanoTime()
        return call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("音频下载失败：HTTP ${response.code}")
            val body = response.body
            val total = body.contentLength().takeIf { it > 0L }
            val host = response.request.url.host
            val receivedAt = System.nanoTime()
            Diag.log(TAG, "start album=$albumId cid=$cid host=$host " +
                "headersMs=${(receivedAt - started) / 1_000_000} bytes=$total")
            var downloaded = 0L
            var reported = false
            var slowChecked = false
            onProgress(0L, total)
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(TRANSFER_BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                        val elapsedMs = (System.nanoTime() - receivedAt) / 1_000_000L
                        if (!reported && elapsedMs >= TRANSFER_LOG_INTERVAL_MS) {
                            reported = true
                            Diag.log(TAG, "transfer album=$albumId cid=$cid host=$host " +
                                "bytes=$downloaded elapsedMs=$elapsedMs")
                        }
                        if (!slowChecked && nextBestBytesPerSecond != null && elapsedMs >= lowSpeedGraceMs) {
                            slowChecked = true
                            val observed = downloaded * 1000L / elapsedMs.coerceAtLeast(1L)
                            // 只在备用线路明显更快时换线，避免用户本身网络慢时反复重试。
                            if (observed < lowSpeedBytesPerSecond &&
                                nextBestBytesPerSecond >= lowSpeedBytesPerSecond &&
                                nextBestBytesPerSecond >= observed * 2
                            ) {
                                throw LineTooSlow(observed)
                            }
                        }
                    }
                }
            }
            if (downloaded <= 0L) throw IOException("音频下载失败：文件为空")
            if (total != null && downloaded != total) {
                throw IOException("音频下载不完整（$downloaded/$total 字节），请重试")
            }
            Result(host, downloaded)
        }
    }

    private class LineTooSlow(val observedBytesPerSecond: Long) : IOException("line too slow")

    private companion object {
        private const val TAG = "AudioCache"
        private const val MAX_ATTEMPTS = 3
        private const val TRANSFER_BUFFER_BYTES = 64 * 1024
        private const val TRANSFER_LOG_INTERVAL_MS = 10_000L
        private const val LOW_SPEED_GRACE_MS = 10_000L
        private const val LOW_SPEED_BYTES_PER_SECOND = 128L * 1024
    }
}
