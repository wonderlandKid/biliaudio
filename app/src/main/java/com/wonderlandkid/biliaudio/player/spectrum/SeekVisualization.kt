package com.wonderlandkid.biliaudio.player.spectrum

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract.Document
import com.wonderlandkid.biliaudio.data.impl.LocalAudioIndex
import com.wonderlandkid.biliaudio.data.impl.audioCacheChanges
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

    internal fun source(track: Track, album: com.wonderlandkid.biliaudio.data.model.Album): Source? {
        if (album.isLocal) {
            val raw = LocalAudioIndex(context).read(album.bvid)[track.uid] ?: return null
            val uri = Uri.parse(raw).takeIf { it.scheme == "content" } ?: return null
            val columns = arrayOf(Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
            val metadata = try {
                context.contentResolver.query(uri, columns, null, null, null)?.use {
                    if (it.moveToFirst()) "${it.getLong(0)}:${it.getLong(1)}" else null
                }
            } catch (_: IllegalArgumentException) { null }
            return Source(uri, metadata.orEmpty(), "local:$uri:$metadata")
        }
        val page = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
        val audio = cache.getCached(page) ?: return null
        return Source(Uri.fromFile(File(audio.filePath)), "${audio.cachedAtMs}:${audio.bytes}", audio.audioQualityId.toString())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun waveform(track: Track) = audioCacheChanges.map {
        try {
            albums.getAlbum(track.albumId)?.let { source(track, it) }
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
            decoder.withLock { load(track, source) }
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
        return File(dir, hash.joinToString("") { "%02x".format(it) })
    }

    internal fun hasWave(track: Track, source: Source) =
        waveFile(track, source).length() == WAVE_BINS.toLong()

    private suspend fun load(track: Track, source: Source): FloatArray {
        val file = waveFile(track, source)
        if (file.length() == WAVE_BINS.toLong()) {
            val saved = runCatching { file.readBytes() }.getOrNull()
            if (saved?.size == WAVE_BINS) return FloatArray(WAVE_BINS) { (saved[it].toInt() and 255) / 255f }
        }
        val values = decodeWave(context, source.uri, track.playbackStartMs * 1000, track.durationMs * 1000)
        saveWave(track, source, values)
        return values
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
            if (files.size > 512) files.sortedBy { it.lastModified() }.take(files.size - 512).forEach { it.delete() }
        } catch (_: java.io.IOException) {
            Diag.log("Play", "waveform cache write failed")
        }
    }
}
