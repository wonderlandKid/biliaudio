package com.wonderlandkid.biliaudio.ui.settings

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.impl.LocalAudioIndex
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import com.wonderlandkid.biliaudio.data.repository.CachedAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface StorageAlbum {
    val album: Album?
    val key: String
    val bytes: Long
    val unknown: Int get() = 0
}

internal data class CachedItemUi(
    val summary: CachedAlbumAudio,
    override val album: Album?,
) : StorageAlbum {
    override val bytes get() = summary.bytes
    override val key = if (summary.albumId > 0L) "album:${summary.albumId}" else "bvid:${summary.bvid}"
}

internal data class LocalItemUi(
    override val album: Album,
    val tracks: Int,
    override val bytes: Long,
    override val unknown: Int,
) : StorageAlbum {
    override val key = "local:${album.id}"
}

// 重新授权后索引可能包含文件夹里的新文件，只统计仍在曲库的曲目。
internal suspend fun localStorage(
    albums: List<Album>,
    orders: Map<Long, List<String>>,
    readIndex: (String) -> Map<String, String>,
    sizeBytes: (String) -> Long?,
): List<LocalItemUi> {
    val counted = mutableSetOf<String>()
    return albums.map { album ->
        val tracks = orders[album.id].orEmpty()
        val index = readOrUnknown { readIndex(album.bvid) }.orEmpty()
        var bytes = 0L
        var unknown = 0
        for (uid in tracks) {
            currentCoroutineContext().ensureActive()
            val url = index[uid]
            if (url != null && !counted.add(url)) continue
            val size = url?.let { readOrUnknown { sizeBytes(it) } }
            if (size == null) unknown++ else bytes += size
        }
        LocalItemUi(album, tracks.size, bytes, unknown)
    }
}

private inline fun <T> readOrUnknown(read: () -> T): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

internal data class CachedPageDetails(
    val audio: CachedAudio,
    val codec: String?,
    val averageKbps: Int?,
)

internal data class CacheManagementUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val cached: List<CachedItemUi> = emptyList(),
    val local: List<LocalItemUi>? = null,
    val isClearing: Boolean = false,
    val message: String? = null,
)

internal class CacheManagementViewModel(
    private val localAudio: LocalAudioIndex,
    private val cacheRepository: AudioCacheRepository,
    private val albumRepository: AlbumRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CacheManagementUiState())
    val uiState: StateFlow<CacheManagementUiState> = _uiState.asStateFlow()

    private val operations = Mutex()

    init {
        reload()
    }

    private suspend fun refresh(): List<Album> {
        val summaries = cacheRepository.listCached()
        val albums = albumRepository.albums.first().associateBy { album -> album.id }
        val items = summaries.map { summary -> CachedItemUi(summary, albums[summary.albumId]) }
        _uiState.update {
            it.copy(cached = items)
        }
        return albums.values.filter { it.isLocal }
    }

    // 文件提供方可能较慢，统计不阻塞缓存展示、删除或清空。
    private fun scanLocal(albums: List<Album>) {
        viewModelScope.launch(Dispatchers.IO) {
            val local = readOrUnknown {
                val orders = albumRepository.trackOrders(albums.map { it.id }.toSet())
                localStorage(albums, orders, localAudio::read, localAudio::sizeBytes)
            }
            _uiState.update {
                if (local == null) it.copy(loadFailed = true, message = "读取本地专辑失败")
                else it.copy(local = local)
            }
        }
    }

    fun reload() {
        viewModelScope.launch {
            operations.withLock {
                _uiState.update { it.copy(isLoading = true, loadFailed = false) }
                try {
                    scanLocal(refresh())
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _uiState.update { it.copy(loadFailed = true, message = "读取缓存失败：${error.message ?: "未知错误"}") }
                } finally {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
    }

    internal suspend fun loadDetails(item: CachedItemUi): List<CachedPageDetails> = withContext(Dispatchers.IO) {
        cacheRepository.listCachedPages(item.summary).map { audio -> readAudioDetails(audio) }
    }

    fun delete(item: CachedItemUi) = clean(
        success = "已删除缓存",
        failure = "删除失败",
    ) { cacheRepository.removeCached(item.summary) }

    fun clearAll() {
        if (_uiState.value.isClearing) return
        clean(success = "已清空全部缓存", failure = "清空失败", clearAll = true) {
            cacheRepository.clearAll()
        }
    }

    private fun clean(
        success: String,
        failure: String,
        clearAll: Boolean = false,
        action: suspend () -> Unit,
    ) {
        if (clearAll) _uiState.update { it.copy(isClearing = true) }
        viewModelScope.launch {
            try {
                operations.withLock {
                    var message = success
                    try {
                        action()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        message = "$failure：${error.message ?: "未知错误"}"
                    }
                    try {
                        refresh()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        message += "。刷新缓存列表失败：${error.message ?: "未知错误"}"
                    }
                    _uiState.update { it.copy(message = message) }
                }
            } finally {
                if (clearAll) _uiState.update { it.copy(isClearing = false) }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}


private fun readAudioDetails(audio: CachedAudio): CachedPageDetails {
    val format = MediaExtractor().let { extractor ->
        try {
            extractor.setDataSource(audio.filePath)
            (0 until extractor.trackCount)
                .asSequence()
                .map(extractor::getTrackFormat)
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }
    val codec = when (format?.getString(MediaFormat.KEY_MIME)) {
        "audio/mp4a-latm" -> "AAC"
        "audio/flac" -> "FLAC"
        "audio/mpeg" -> "MP3"
        else -> null
    }
    val durationMs = format?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }
        ?.getLong(MediaFormat.KEY_DURATION)?.div(1_000L)?.takeIf { it > 0L }
        ?: readDurationMs(audio.filePath)
    val averageKbps = durationMs?.let { (audio.bytes * 8.0 / it).roundToInt() }
    return CachedPageDetails(audio, codec, averageKbps)
}

private fun readDurationMs(path: String): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0L }
    } catch (_: Exception) {
        null
    } finally {
        retriever.release()
    }
}
