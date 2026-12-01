package com.wonderlandkid.biliaudio.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AudioCacheRepository
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 缓存管理列表项：一张专辑的聚合缓存 + 关联的专辑（已删除时为 null）。 */
data class CachedItemUi(
    val summary: CachedAlbumAudio,
    val album: Album?,
) {
    val key: String
        get() = if (summary.albumId > 0L) "album:${summary.albumId}" else "bvid:${summary.bvid}"
}

data class CacheManagementUiState(
    val isLoading: Boolean = true,
    val items: List<CachedItemUi> = emptyList(),
    val totalBytes: Long = 0L,
    val isClearing: Boolean = false,
    val message: String? = null,
)

/**
 * 缓存管理页：列出应用私有目录里的专辑音频缓存（按专辑聚合多 P），支持逐条删除与清空。
 *
 * 缓存本身不写数据库；这里通过 AudioCacheRepository 扫目录，再按 albumId 关联专辑标题/封面。
 * 若专辑已被删除但缓存文件还在（历史遗留），仍会展示并允许删除。
 */
class CacheManagementViewModel(
    private val cacheRepository: AudioCacheRepository,
    private val albumRepository: AlbumRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CacheManagementUiState())
    val uiState: StateFlow<CacheManagementUiState> = _uiState.asStateFlow()

    private val operations = Mutex()

    init {
        reload()
    }

    private suspend fun refresh() {
        val summaries = cacheRepository.listCached()
        val albums = albumRepository.albums.first().associateBy { album -> album.id }
        val items = summaries.map { summary -> CachedItemUi(summary, albums[summary.albumId]) }
        _uiState.update { it.copy(items = items, totalBytes = items.sumOf { item -> item.summary.bytes }) }
    }

    fun reload() {
        viewModelScope.launch {
            operations.withLock {
                _uiState.update { it.copy(isLoading = true) }
                try {
                    refresh()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    _uiState.update { it.copy(message = "读取缓存失败：${error.message ?: "未知错误"}") }
                } finally {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
        }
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
