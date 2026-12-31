package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.model.STANDARD_FLAC_ID
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import com.wonderlandkid.biliaudio.data.repository.CachedAudio
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.util.Diag
import java.io.File
import java.io.IOException
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

// 只在完整文件提交或删除后刷新视图，下载过程不触发重读。
private val cacheRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
internal val audioCacheChanges: kotlinx.coroutines.flow.StateFlow<Long> = cacheRevision

/** 缓存完整分 P 的源音轨，供该分 P 的所有分曲离线播放。见 docs/OFFLINE_CACHE.md。 */
class AudioCacheRepositoryImpl(
    private val context: Context,
    private val streamResolver: MediaStreamResolver,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) : AudioCacheRepository {

    private val dir = File(context.filesDir, "audio_cache").apply { mkdirs() }

    private val writers = CacheWriters()
    private val publicationLock = Any()
    private val lines = AudioLineProbe(client)
    private val downloader = AudioDownloader(client)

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
        quality: CacheQuality,
        expected: CachedAudio?,
        onProgress: (CacheDownloadProgress) -> Unit,
    ): List<CachedAudio> = withContext(Dispatchers.IO) {
        val targets = AudioCacheLogic.targetPages(album.cid, album.page, tracks)
        if (targets.isEmpty()) throw IllegalStateException("专辑没有可缓存的分 P")
        val batchKey = expected?.let {
            require(targets.size == 1 && quality == CacheQuality.LOSSLESS)
            AudioCacheLogic.keyOf(album.bvid, targets.single().cid)
        }
        writers.write(batchKey, { dir.usableSpace > 4_000_000_000L }) { beginConversion ->
            val result = mutableListOf<CachedAudio>()
            targets.forEachIndexed { index, page ->
                val key = AudioCacheLogic.keyOf(album.bvid, page.cid)
                val existing = readCached(key, fallbackPage = page.page)
                // 批量预览后缓存可能已删除或换档，锁内核对，避免重新下载或覆盖。
                check(expected == null || existing == expected) { "原缓存已变更，请重新扫描" }
                if (existing != null && quality.accepts(existing.audioQualityId)) {
                    result += existing
                    return@forEachIndexed
                }
                check(!File(dir, "$key.rollback").exists()) { "旧缓存尚未恢复" }
                val progress = CacheDownloadProgress(index + 1, targets.size)
                onProgress(progress)
                val pageAlbum = album.copy(cid = page.cid, page = page.page)
                val cached = try {
                    val convert = quality == CacheQuality.LOSSLESS
                    val source = when {
                        convert && existing?.isHiRes == true -> null
                        convert || quality == CacheQuality.HI_RES -> streamResolver.resolveForHiResUpgrade(pageAlbum)
                        else -> streamResolver.resolve(pageAlbum, forceStandardQuality = quality == CacheQuality.AAC)
                    }
                    // 目标无损不可用时只给新分 P 缓存普通音轨，不用回退流替换已有缓存。
                    val id = source?.audioQualityId ?: StreamSelector.HI_RES_ID
                    if (existing != null && !quality.accepts(id) && !(convert && id == StreamSelector.HI_RES_ID)) {
                        result += existing
                        return@forEachIndexed
                    }
                    storePage(key, pageAlbum, source, existing != null, convert && id == StreamSelector.HI_RES_ID,
                        progress, onProgress, beginConversion)
                } catch (cancellation: CancellationException) {
                    // 取消后重新申请地址，避免重试时一直复用慢线路。
                    streamResolver.invalidate(album.id)
                    throw cancellation
                } catch (throwable: Throwable) {
                    throw cacheFailure(index, targets.size, result.size, throwable)
                }
                cacheRevision.update { it + 1 }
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
        // 只读已发布的元数据，不能让列表排在整段下载和转码之后。
        val entries = scanEntries()
        writers.cleanIfIdle {
            deleteLegacyVideoFiles()
            val abandoned = dir.listFiles().orEmpty().filter {
                it.isFile && it.name.endsWith(".part") && !File(dir, it.name.substringBefore('.') + ".rollback").exists()
            }
            deleteFiles(abandoned)
        }
        AudioCacheLogic.groupByAlbum(entries)
    }

    override suspend fun remove(album: Album) = removeKeys {
        AudioCacheLogic.keysToRemove(album.id, album.bvid, album.cid, it)
    }

    override suspend fun removeCached(item: CachedAlbumAudio) = removeKeys {
        AudioCacheLogic.keysToRemoveForGroup(item, it)
    }

    private suspend fun removeKeys(keysOf: (List<CachedAudioMeta>) -> Set<String>) = withContext(Dispatchers.IO) {
        writers.exclusive {
            deleteFiles(keysOf(scanEntries()).flatMap(::filesForKey))
            cacheRevision.update { it + 1 }
        }
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        writers.exclusive {
            val files = dir.listFiles() ?: throw IOException("无法读取缓存目录")
            deleteFiles(files.asList())
            cacheRevision.update { it + 1 }
        }
    }

    // ------------------------------------------------------------------ 内部实现

    /** source 为空时直接从当前 Hi-Res 缓存转换，提交前不改原文件。 */
    private suspend fun storePage(
        key: String, album: Album, source: ResolvedStreams?, replace: Boolean, convert: Boolean,
        progress: CacheDownloadProgress, report: (CacheDownloadProgress) -> Unit,
        beginConversion: suspend () -> Unit,
    ): CachedAudio {
        val target = File(dir, "$key.m4a")
        val temp = File(dir, "$key.part")
        val converted = File(dir, "$key.flac.part")
        val pending = File(dir, "$key.properties.part")
        temp.delete()
        try {
            if (source != null) {
                val urls = lines.ranked(album, source)
                downloader.download(album.id, album.cid, urls, source.headers, temp) { bytes, total ->
                    report(progress.copy(completed = bytes, total = total))
                }
            }
            if (convert) {
                beginConversion()
                Diag.log(TAG, "convert cid=${album.cid} local=${source == null}")
                standardFlac(context, if (source == null) target else temp, converted) { time, duration ->
                    report(progress.copy(completed = time, total = duration, converting = true))
                }
            }
            val id = if (convert) STANDARD_FLAC_ID else requireNotNull(source).audioQualityId
            val label = if (convert) "标准无损 · FLAC 16bit" else requireNotNull(source).audioQualityLabel
            val now = System.currentTimeMillis()
            writeProperties(pending, album, id, label, now)
            currentCoroutineContext().ensureActive()
            publishDownload(key, target, if (convert) converted else temp, File(dir, "$key.properties"), pending, replace)
            Diag.log(TAG, "cached album=${album.id} cid=${album.cid} quality=$label bytes=${target.length()}")
            return CachedAudio(album.id, album.bvid, album.cid, album.page, target.absolutePath, id, label, target.length(), now)
        } finally {
            temp.delete()
            converted.delete()
            if (!File(dir, "$key.rollback").exists()) pending.delete()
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
        val previous = File(dir, "$key.rollback")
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
        qualityId: Int,
        label: String,
        cachedAtMs: Long,
    ) {
        val props = Properties().apply {
            setProperty("albumId", album.id.toString())
            setProperty("bvid", album.bvid)
            setProperty("cid", album.cid.toString())
            setProperty("page", album.page.toString())
            setProperty("qualityId", qualityId.toString())
            setProperty("qualityLabel", label)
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
            // 元数据改名是提交点。新事务可双向换音质，不能再按 Hi-Res 标志推断提交状态。
            val backup = File(dir, "$key.rollback")
            if (backup.exists()) {
                if (File(dir, "$key.properties.part").exists()) restorePrevious(backup, audio)
                else backup.delete()
            }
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
        "$key.m4a", "$key.properties", "$key.part", "$key.properties.part", "$key.previous", "$key.rollback", "$key.flac.part",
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

        /** 旧版歌词视频缓存文件后缀（`<bvid>_<cid>_video.*`）。 */
        private const val VIDEO_SUFFIX = "_video"
    }
}
