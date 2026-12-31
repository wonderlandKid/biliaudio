package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.util.Diag
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
) {
    private val probe = AudioLineProbe(client)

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
        val remaining = candidates.take(MAX_ATTEMPTS).toMutableList()
        var partial: AudioResume? = null
        repeat(MAX_ATTEMPTS) { index ->
            val candidate = remaining.removeAt(0)
            val state = ProgressState(partial)
            try {
                val result = transfer(albumId, cid, candidate, remaining, headers, temp, onProgress, state)
                if (index > 0) Diag.log(TAG, "line switched album=$albumId cid=$cid host=${result.host} attempt=${index + 1}")
                return result
            } catch (local: LocalWriteException) {
                Diag.log(TAG, "line abort album=$albumId cid=$cid reason=local-write")
                throw local
            } catch (error: IOException) {
                coroutineContext.ensureActive()
                if (remaining.isEmpty() || index + 1 == MAX_ATTEMPTS) throw error
                partial = state.file?.takeIf { state.downloaded in 1 until it.total }
                    ?.copy(offset = state.downloaded)
                state.preferred?.let { url ->
                    val best = remaining.indexOfFirst { it.url == url }
                    remaining.add(0, remaining.removeAt(best))
                    if (remaining.size == 1) remaining.add(candidate)
                }
                Diag.log(TAG, "line retry album=$albumId cid=$cid host=${candidate.host} " +
                    "offset=${partial?.offset ?: 0} reason=${error.javaClass.simpleName}")
            }
        }
        error("音频下载失败")
    }

    private suspend fun transfer(
        albumId: Long,
        cid: Long,
        candidate: LineCandidate,
        backups: List<LineCandidate>,
        headers: Map<String, String>,
        temp: File,
        onProgress: (Long, Long?) -> Unit,
        state: ProgressState,
    ): Result = coroutineScope {
        val request = Request.Builder()
            .url(candidate.url)
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("Accept-Encoding", "identity")
            .apply { state.file?.request(this) }
            .build()
        val call = client.newCall(request)
        // 阻塞读期间由旁路协程监听取消，用户点取消后立即 cancel Call，不等网络超时。
        val cancelWatcher = launch {
            try {
                awaitCancellation()
            } finally {
                if (!state.finished) call.cancel()
            }
        }
        val monitor = if (backups.isEmpty()) null else launch(Dispatchers.IO) {
            val policy = SlowLinePolicy()
            var lastBytes = state.downloaded
            var lastAt = System.nanoTime()
            while (isActive) {
                delay(lowSpeedWindowMs)
                val now = System.nanoTime()
                val bytes = state.downloaded
                val speed = (bytes - lastBytes) * 1_000_000_000L / (now - lastAt).coerceAtLeast(1)
                lastAt = now
                lastBytes = bytes
                val file = state.file ?: continue
                if (bytes * 10 >= file.total * 9) break
                if (!policy.shouldProbe(speed)) continue
                val best = probe.fastestBackup(backups, headers, file)
                Diag.log(TAG, "line recheck cid=$cid host=${candidate.host} bps=$speed " +
                    "backup=${best?.host} backupBps=${best?.bytesPerSecond}")
                if (best != null && policy.faster(speed, best.bytesPerSecond) &&
                    state.downloaded * 10 < file.total * 9) {
                    state.preferred = best.url
                    call.cancel()
                    break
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
        return call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("音频下载失败：HTTP ${response.code}")
            val body = response.body
            if (!response.header("Content-Encoding", "identity").equals("identity", ignoreCase = true)) {
                throw IOException("音频传输编码不支持续传")
            }
            val input = body.byteStream()
            val resume = state.file
            when (response.code) {
                200 -> {
                    state.downloaded = 0
                    state.file = AudioResume.from(response)
                }
                206 -> (resume ?: throw IOException("意外的部分响应")).verify(response, input, temp)
                else -> throw IOException("音频响应异常：HTTP ${response.code}")
            }
            val total = state.file?.total
            val host = response.request.url.host
            val receivedAt = System.nanoTime()
            Diag.log(TAG, "start album=$albumId cid=$cid host=$host " +
                "headersMs=${(receivedAt - started) / 1_000_000} bytes=$total offset=${state.downloaded}")
            val initial = state.downloaded
            var downloaded = initial
            var reported = false
            onProgress(downloaded, total)
            val output = try {
                FileOutputStream(temp, downloaded > 0)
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
                            "bytes=${downloaded - initial} elapsedMs=$elapsedMs")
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

    private class ProgressState(@Volatile var file: AudioResume?) {
        @Volatile var downloaded = file?.offset ?: 0L
        @Volatile var preferred: String? = null
        @Volatile var finished = false
    }

    private class LocalWriteException(cause: IOException) :
        IOException("缓存写入失败：${cause.message ?: "存储空间或文件权限异常"}", cause)

    private companion object {
        private const val TAG = "AudioCache"
        private const val MAX_ATTEMPTS = 3
        private const val TRANSFER_BUFFER_BYTES = 64 * 1024
        private const val TRANSFER_LOG_INTERVAL_MS = 10_000L
        private const val LOW_SPEED_WINDOW_MS = 5_000L
    }
}

internal class SlowLinePolicy {
    private var windows = 0

    fun shouldProbe(bytesPerSecond: Long): Boolean {
        windows = if (bytesPerSecond in 0 until 1_000_000L) windows + 1 else 0
        if (windows < 3) return false
        windows = 0
        return true
    }

    fun faster(current: Long, backup: Long) = backup * 2 >= current * 3
}
