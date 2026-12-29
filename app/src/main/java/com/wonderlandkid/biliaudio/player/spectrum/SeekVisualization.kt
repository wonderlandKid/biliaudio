package com.wonderlandkid.biliaudio.player.spectrum

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract.Document
import com.wonderlandkid.biliaudio.data.impl.LocalAudioIndex
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest

internal enum class SeekStyle { LOUDNESS, LIVE, WAVE }

internal enum class MiniStyle { FILL, BOTH, COVER, LIQUID, LINE, NONE }

internal class SeekVisualization(
    private val context: Context,
    private val albums: AlbumRepository,
    private val cache: AudioCacheRepository,
) {
    private val preferences = context.getSharedPreferences("seek_visualization", Context.MODE_PRIVATE)
    private val selected = MutableStateFlow(
        SeekStyle.entries.find { it.name == preferences.getString("style", null) }
            ?: if (preferences.getBoolean("live", false)) SeekStyle.LIVE else SeekStyle.LOUDNESS,
    )
    val style = selected.asStateFlow()
    private val mini = MutableStateFlow(readMiniStyle())
    val miniStyle = mini.asStateFlow()
    internal val decoder = Mutex()

    private fun readMiniStyle(): MiniStyle {
        val saved = preferences.getString("mini_style", null) ?: run {
            // 兼容 0.117.9 和 0.117.10 的独立偏好。
            val legacy = context.getSharedPreferences("mini_lab", Context.MODE_PRIVATE)
            legacy.getString("style", null)?.also { preferences.edit().putString("mini_style", it).apply() }
        }
        return MiniStyle.entries.firstOrNull { it.name == saved } ?: MiniStyle.LINE
    }

    fun setMiniStyle(value: MiniStyle) {
        if (mini.value == value) return
        preferences.edit().putString("mini_style", value.name).apply()
        mini.value = value
        Diag.log("Play", "mini progress style=$value")
    }

    fun setStyle(value: SeekStyle) {
        preferences.edit().putString("style", value.name).apply()
        selected.value = value
        Diag.log("Play", "seek visualization style=$value")
    }

    internal data class Source(val uri: Uri, val revision: String, val quality: String)

    // 每次扫描或整组计算独立使用，避免逐曲重读同一份 SAF 索引和分 P 缓存元数据。
    inner class Sources {
        private val local = mutableMapOf<String, Map<String, String>>()
        private val pages = mutableMapOf<Pair<String, Long>, Source?>()

        fun source(track: Track, album: Album): Source? {
            if (!album.isLocal) {
                val page = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
                val key = page.bvid to page.cid
                if (key !in pages) pages[key] = cache.getCached(page)?.let {
                    Source(Uri.fromFile(File(it.filePath)), "${it.cachedAtMs}:${it.bytes}", it.audioQualityId.toString())
                }
                return pages[key]
            }
            val index = local.getOrPut(album.bvid) { LocalAudioIndex(context).read(album.bvid) }
            val raw = index[track.uid] ?: return null
            val uri = Uri.parse(raw).takeIf { it.scheme == "content" } ?: return null
            val columns = arrayOf(Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
            val metadata = try {
                context.contentResolver.query(uri, columns, null, null, null)?.use {
                    if (it.moveToFirst()) "${it.getLong(0)}:${it.getLong(1)}" else null
                }
            } catch (_: IllegalArgumentException) { null }
            return Source(uri, metadata.orEmpty(), "local:$uri:$metadata")
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun waveform(track: Track) = audioCacheChanges.map {
        try {
            albums.getAlbum(track.albumId)?.let { Sources().source(track, it) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Diag.log("Play", "waveform source unavailable ${error.javaClass.simpleName}")
            null
        }
    }.distinctUntilChanged().transformLatest<Source?, FloatArray?> { source ->
        emit(null)
        if (source == null || track.durationMs <= 0) return@transformLatest
        val values = try {
            load(track, source)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Diag.log("Play", "waveform decode failed ${error.javaClass.simpleName}")
            null
        }
        emit(values?.let(::waveDisplayLevels))
    }.flowOn(Dispatchers.IO)

    private fun waveFile(track: Track, source: Source): File {
        val identity = "v1:${source.uri}:${source.revision}:${track.playbackStartMs}:${track.durationMs}"
        val hash = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
        val dir = File(context.cacheDir, "waveforms")
        return File(dir, hash.toHexString())
    }

    internal fun hasWave(track: Track, source: Source) =
        waveFile(track, source).length() == WAVE_BINS.toLong()

    private fun File.readWave(): FloatArray? {
        if (length() != WAVE_BINS.toLong()) return null
        val saved = runCatching { readBytes() }.getOrNull() ?: return null
        if (saved.size != WAVE_BINS) return null
        return FloatArray(WAVE_BINS) { (saved[it].toInt() and 255) / 255f }
    }

    internal suspend fun load(track: Track, source: Source): FloatArray {
        val file = waveFile(track, source)
        // 命中缓存不用排队。等待解码器期间响度分析也可能已经写好同一份波形。
        return file.readWave() ?: decoder.withLock {
            file.readWave() ?: decodeWave(context, source.uri, track.playbackStartMs * 1000, track.durationMs * 1000)
                .also { saveWave(track, source, it) }
        }
    }

    internal fun saveWave(track: Track, source: Source, values: FloatArray) {
        val file = waveFile(track, source)
        val dir = requireNotNull(file.parentFile)
        // 派生缓存可随时删除。磁盘写入失败不影响已经完成的分析。
        try {
            dir.mkdirs()
            val tmp = File(dir, "pending")
            tmp.writeBytes(ByteArray(WAVE_BINS) { (values[it] * 255).toInt().toByte() })
            if (!tmp.renameTo(file)) tmp.delete()
            val files = dir.listFiles().orEmpty()
            if (files.size > 512) {
                // 分批淘汰，避免每首歌都排序并在比较器内反复访问文件系统。
                files.map { it to it.lastModified() }.sortedBy { it.second }.take(files.size - 480)
                    .forEach { it.first.delete() }
            }
        } catch (_: java.io.IOException) {
            Diag.log("Play", "waveform cache write failed")
        }
    }
}
