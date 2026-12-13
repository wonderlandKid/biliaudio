package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import com.wonderlandkid.biliaudio.data.repository.CachedAudio
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import java.util.Properties
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

// 只在完整文件提交或删除后刷新视图，下载过程不触发重读。
private val cacheRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
internal val audioCacheChanges: kotlinx.coroutines.flow.StateFlow<Long> = cacheRevision

/** 缓存完整分 P 的源音轨，供该分 P 的所有分曲离线播放。见 docs/OFFLINE_CACHE.md。 */
class AudioCacheRepositoryImpl(
    context: Context,
    private val streamResolver: MediaStreamResolver,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) : AudioCacheRepository {

    private val dir = File(context.filesDir, "audio_cache").apply { mkdirs() }

    /** 串行化缓存操作：同一专辑重复点击/并发调用不会重复下载同一个分 P。 */
    private val cacheMutex = Mutex()
    private val publicationLock = Any()
    private val lines = AudioLineProbe(client)

    override fun getCached(album: Album): CachedAudio? =
        readCached(AudioCacheLogic.keyOf(album.bvid, album.cid), fallbackPage = album.page)

    override fun getCachedSummary(album: Album, tracks: List<Track>): CachedAlbumAudio {
        val targets = AudioCacheLogic.targetPages(album.cid, album.page, tracks)
        val cached = targets.mapNotNull { page ->
            readCachedMeta(AudioCacheLogic.keyOf(album.bvid, page.cid))?.copy(page = page.page)
        }
        return AudioCacheLogic.summarize(
            albumId = album.id,
            bvid = album.bvid,
            targets = targets,
            cached = cached,
        )
    }

    override suspend fun cache(
        album: Album,
        tracks: List<Track>,
        upgradeToHiRes: Boolean,
        onProgress: (CacheDownloadProgress) -> Unit,
    ): List<CachedAudio> = withContext(Dispatchers.IO) {
        val targets = AudioCacheLogic.targetPages(album.cid, album.page, tracks)
        if (targets.isEmpty()) throw IllegalStateException("专辑没有可缓存的分 P")
        cacheMutex.withLock {
            val result = mutableListOf<CachedAudio>()
            targets.forEachIndexed { index, page ->
                val key = AudioCacheLogic.keyOf(album.bvid, page.cid)
                val existing = readCached(key, fallbackPage = page.page)
                if (existing != null && (!upgradeToHiRes || existing.audioQualityId == StreamSelector.HI_RES_ID)) {
                    result += existing
                    Diag.log(TAG, "skip exists album=${album.id} cid=${page.cid} page=${page.page}")
                    return@forEachIndexed
                }
                val progress = CacheDownloadProgress(index + 1, targets.size)
                onProgress(progress)
                val pageAlbum = album.copy(cid = page.cid, page = page.page)
                val streams = try {
                    if (upgradeToHiRes) streamResolver.resolveForHiResUpgrade(pageAlbum)
                    else streamResolver.resolve(pageAlbum)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    throw cacheFailure(index, targets.size, result.size, throwable)
                }
                if (upgradeToHiRes && streams.audioQualityId != StreamSelector.HI_RES_ID) {
                    existing?.let(result::add)
                    Diag.log(TAG, "Hi-Res unavailable album=${album.id} cid=${page.cid}")
                    return@forEachIndexed
                }
                val cached = try {
                    download(key, pageAlbum, streams, replaceExisting = existing != null) { downloaded, total ->
                        onProgress(progress.copy(downloadedBytes = downloaded, totalBytes = total))
                    }
                } catch (cancellation: CancellationException) {
                    // 取消后重新申请地址，避免重试时一直复用慢线路。
                    streamResolver.invalidate(album.id)
                    throw cancellation
                } catch (throwable: Throwable) {
                    throw cacheFailure(index, targets.size, result.size, throwable)
                }
                cacheRevision.value += 1
                result += cached
            }
            result
        }
    }

    override suspend fun listCachedPages(group: CachedAlbumAudio): List<CachedAudio> = withContext(Dispatchers.IO) {
        group.cids.mapNotNull { cid -> readCached(AudioCacheLogic.keyOf(group.bvid, cid)) }
            .sortedWith(compareBy<CachedAudio> { it.page.takeIf { page -> page > 0 } ?: Int.MAX_VALUE }.thenBy { it.cid })
    }

    override suspend fun listCached(): List<CachedAlbumAudio> = withContext(Dispatchers.IO) {
        // v0.27.0 起不再缓存歌词视频：顺手清理旧版本遗留的视频缓存文件。
        cacheMutex.withLock {
            deleteLegacyVideoFiles()
            // 进程被终止时可能来不及走下载的 finally。锁内只会清理无人使用的临时文件。
            val abandoned = dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".part") }
            deleteFiles(abandoned)
            AudioCacheLogic.groupByAlbum(scanEntries())
        }
    }

    override suspend fun remove(album: Album) = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            val keys = AudioCacheLogic.keysToRemove(album.id, album.bvid, album.cid, scanEntries())
            deleteFiles(keys.flatMap(::filesForKey))
            cacheRevision.value += 1
        }
    }

    override suspend fun removeCached(item: CachedAlbumAudio) = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            val keys = AudioCacheLogic.keysToRemoveForGroup(item, scanEntries())
            deleteFiles(keys.flatMap(::filesForKey))
            cacheRevision.value += 1
        }
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            val files = dir.listFiles() ?: throw IOException("无法读取缓存目录")
            deleteFiles(files.asList())
            cacheRevision.value += 1
        }
    }

    // ------------------------------------------------------------------ 内部实现

    /** 下载单个分 P 的音频文件并写元数据；失败清理 .part 后抛出。 */
    private suspend fun download(
        key: String,
        album: Album,
        streams: ResolvedStreams,
        replaceExisting: Boolean,
        onProgress: (Long, Long?) -> Unit,
    ): CachedAudio {
        val target = File(dir, "$key.m4a")
        val temp = File(dir, "$key.part")
        val metadata = File(dir, "$key.properties")
        val pendingMetadata = File(dir, "$key.properties.part")
        // 同一音轨的主/备地址测速选最快线路，避免固定用第一条慢线。
        val audioUrl = lines.choose(album, streams)
        val request = Request.Builder()
            .url(audioUrl)
            .apply { streams.headers.forEach { (name, value) -> header(name, value) } }
            .build()
        val call = client.newCall(request)
        temp.delete()
        try {
            return coroutineScope {
                val transfer = async {
                    val started = System.nanoTime()
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("音频下载失败：HTTP ${response.code}")
                        }
                        val body = response.body
                        val total = body.contentLength().takeIf { it > 0L }
                        val host = response.request.url.host
                        val received = System.nanoTime()
                        Diag.log(TAG, "start album=${album.id} cid=${album.cid} host=$host " +
                            "headersMs=${(received - started) / 1_000_000} bytes=$total")
                        var reported = false
                        var downloaded = 0L
                        onProgress(downloaded, total)
                        body.byteStream().use { input ->
                            temp.outputStream().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    downloaded += read
                                    if (!reported && System.nanoTime() - received >= 10_000_000_000L) {
                                        reported = true
                                        val elapsedMs = (System.nanoTime() - received) / 1_000_000
                                        Diag.log(TAG, "transfer album=${album.id} cid=${album.cid} host=$host " +
                                            "bytes=$downloaded elapsedMs=$elapsedMs")
                                    }
                                    onProgress(downloaded, total)
                                }
                            }
                        }
                        if (downloaded <= 0L) throw IllegalStateException("音频下载失败：文件为空")
                        if (total != null && downloaded != total) {
                            throw IllegalStateException("音频下载不完整（$downloaded/$total 字节），请重试")
                        }
                        coroutineContext.ensureActive()
                        val cachedAt = System.currentTimeMillis()
                        writeProperties(pendingMetadata, album, streams, cachedAt)
                        publishDownload(key, target, temp, metadata, pendingMetadata, replaceExisting)
                        Diag.log(
                            TAG,
                            "cached album=${album.id} bvid=${album.bvid} cid=${album.cid} page=${album.page} " +
                                "quality=${streams.audioQualityLabel} bytes=${target.length()}",
                        )
                        CachedAudio(
                            albumId = album.id,
                            bvid = album.bvid,
                            cid = album.cid,
                            page = album.page,
                            filePath = target.absolutePath,
                            audioQualityId = streams.audioQualityId,
                            audioQualityLabel = streams.audioQualityLabel,
                            bytes = target.length(),
                            cachedAtMs = cachedAt,
                        )
                    }
                }
                try {
                    transfer.await()
                } finally {
                    // 中断正在阻塞的 socket 读取，外层等待写文件结束后再清理。
                    call.cancel()
                }
            }
        } catch (error: IOException) {
            // 主动关闭 socket 会让阻塞读取抛 IOException，取消应沿用协程状态。
            coroutineContext.ensureActive()
            throw error
        } finally {
            temp.delete()
            pendingMetadata.delete()
        }
    }

    private fun publishDownload(
        key: String,
        target: File,
        temp: File,
        metadata: File,
        pendingMetadata: File,
        replaceExisting: Boolean,
    ) = synchronized(publicationLock) {
        // 新文件下载完整后才暂存旧文件，元数据提交前可恢复。
        val previous = File(dir, "$key.previous")
        if (replaceExisting && !target.renameTo(previous)) {
            throw IOException("无法暂存原音频缓存")
        }
        try {
            if (!temp.renameTo(target)) throw IOException("无法提交缓存音频")
            if (!pendingMetadata.renameTo(metadata)) throw IOException("无法提交缓存元数据")
        } catch (error: IOException) {
            if (previous.exists()) restorePrevious(previous, target) else target.delete()
            throw error
        }
        previous.delete()
        Unit
    }

    private fun cacheFailure(index: Int, total: Int, done: Int, cause: Throwable): Throwable {
        val progress = if (done > 0) "（已缓存 $done/$total 个分P）" else ""
        val reason = cause.message?.takeIf { it.isNotBlank() } ?: "未知错误"
        return IllegalStateException("缓存第 ${index + 1}/$total 个分P失败$progress：$reason", cause)
    }

    private fun writeProperties(
        file: File,
        album: Album,
        streams: ResolvedStreams,
        cachedAtMs: Long,
    ) {
        val props = Properties().apply {
            setProperty("albumId", album.id.toString())
            setProperty("bvid", album.bvid)
            setProperty("cid", album.cid.toString())
            setProperty("page", album.page.toString())
            setProperty("qualityId", streams.audioQualityId.toString())
            setProperty("qualityLabel", streams.audioQualityLabel)
            setProperty("cachedAtMs", cachedAtMs.toString())
        }
        file.outputStream().use { props.store(it, "BiliAudio audio cache") }
    }

    private fun readCached(key: String, fallbackPage: Int = 0): CachedAudio? {
        val meta = readCachedMeta(key) ?: return null
        return CachedAudio(
            albumId = meta.albumId,
            bvid = meta.bvid,
            cid = meta.cid,
            page = if (meta.page > 0) meta.page else fallbackPage,
            filePath = File(dir, "$key.m4a").absolutePath,
            audioQualityId = meta.audioQualityId,
            audioQualityLabel = meta.audioQualityLabel,
            bytes = meta.bytes,
            cachedAtMs = meta.cachedAtMs,
        )
    }

    private fun readCachedMeta(key: String): CachedAudioMeta? = synchronized(publicationLock) {
        val audio = File(dir, "$key.m4a")
        val meta = File(dir, "$key.properties")
        if (!meta.isFile) return@synchronized null
        runCatching {
            val props = Properties().apply { meta.inputStream().use { load(it) } }
            val previous = File(dir, "$key.previous")
            if (previous.exists()) {
                // 升级以元数据发布为提交点。进程中断后，普通音质元数据仍指向旧音频。
                if (props.getProperty("qualityId")?.toIntOrNull() == StreamSelector.HI_RES_ID) {
                    previous.delete()
                } else {
                    restorePrevious(previous, audio)
                }
            }
            if (!audio.isFile || audio.length() <= 0L) return@synchronized null
            cachedMetaOf(key, props, audio.length())
        }.getOrNull()
    }

    private fun restorePrevious(previous: File, target: File) {
        if (!previous.renameTo(target)) throw IOException("无法恢复原音频缓存")
    }

    private fun cachedMetaOf(key: String, props: Properties, bytes: Long): CachedAudioMeta {
        val bvid = props.getProperty("bvid")?.takeIf { it.isNotBlank() }
            ?: key.substringBefore('_')
        val cid = props.getProperty("cid")?.toLongOrNull()
            ?: key.substringAfter('_', "").toLongOrNull()
            ?: 0L
        return CachedAudioMeta(
            key = key,
            albumId = props.getProperty("albumId")?.toLongOrNull() ?: 0L,
            bvid = bvid,
            cid = cid,
            page = props.getProperty("page")?.toIntOrNull() ?: 0,
            audioQualityId = props.getProperty("qualityId")?.toIntOrNull() ?: 0,
            audioQualityLabel = props.getProperty("qualityLabel").orEmpty(),
            bytes = bytes,
            cachedAtMs = props.getProperty("cachedAtMs")?.toLongOrNull() ?: 0L,
        )
    }

    /** 扫描目录里完整（音频文件存在且非空）的音频缓存元数据。 */
    private fun scanEntries(): List<CachedAudioMeta> =
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".properties") }
            .mapNotNull { meta ->
                val key = meta.nameWithoutExtension
                // 旧版歌词视频缓存的 properties（<key>_video.properties）不再属于音频缓存
                if (key.endsWith(VIDEO_SUFFIX)) return@mapNotNull null
                readCachedMeta(key)
            }

    private fun filesForKey(key: String): List<File> = listOf(
        "$key.m4a", "$key.properties", "$key.part", "$key.properties.part", "$key.previous",
        "$key$VIDEO_SUFFIX.mp4", "$key$VIDEO_SUFFIX.part", "$key$VIDEO_SUFFIX.properties",
    ).map { File(dir, it) }

    private fun deleteFiles(files: List<File>) {
        val failures = files.count { file -> file.exists() && !file.delete() && file.exists() }
        if (failures > 0) throw IOException("有 $failures 个缓存文件未能删除")
    }

    /** 清理旧版本（≤v0.26.1）遗留的歌词视频缓存文件。 */
    private fun deleteLegacyVideoFiles() {
        dir.listFiles().orEmpty()
            .filter { it.isFile && it.name.substringBeforeLast('.').endsWith(VIDEO_SUFFIX) }
            .forEach { it.delete() }
    }

    private companion object {
        private const val TAG = "AudioCache"
        private const val DEFAULT_BUFFER_SIZE = 64 * 1024

        /** 旧版歌词视频缓存文件后缀（`<bvid>_<cid>_video.*`）。 */
        private const val VIDEO_SUFFIX = "_video"
    }
}
