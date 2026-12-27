package com.wonderlandkid.biliaudio.ui.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.PlaylistWithTracks
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import com.wonderlandkid.biliaudio.data.repository.alignGroupedSongs
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.highlights
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class PlaylistDetailExtra(
    val message: String? = null,
    val deleted: Boolean = false,
    val isDeleting: Boolean = false,
    val deleteError: String? = null,
    val isSaving: Boolean = false,
)

data class PlaylistDetailUiState(
    val playlist: PlaylistWithTracks? = null,
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val allSongs: List<TrackWithAlbum> = emptyList(),
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
    val message: String? = null,
    val deleted: Boolean = false,
    val isDeleting: Boolean = false,
    val deleteError: String? = null,
    val isSaving: Boolean = false,
)

private data class PlaylistContent(
    val playlist: PlaylistWithTracks? = null,
    val songs: List<TrackWithAlbum> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailViewModel(
    private val playlistId: Long,
    private val playlistRepository: PlaylistRepository,
    albumRepository: AlbumRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val extra = MutableStateFlow(PlaylistDetailExtra())
    private val loadAttempt = MutableStateFlow(0)

    private val content = loadAttempt.flatMapLatest {
        combine(playlistRepository.playlistWithTracks(playlistId), albumRepository.songs) { playlist, songs ->
            PlaylistContent(playlist = playlist, songs = songs)
        }.onStart { emit(PlaylistContent(isLoading = true)) }
            .catch { emit(PlaylistContent(error = "暂时无法读取歌单，请重试。")) }
    }

    private val playbackHighlight = playbackController.state.highlights()

    val uiState: StateFlow<PlaylistDetailUiState> = combine(
        content,
        playbackHighlight,
        extra,
    ) { loaded, highlight, extraState ->
        PlaylistDetailUiState(
            playlist = loaded.playlist,
            isLoading = loaded.isLoading,
            loadError = loaded.error,
            allSongs = loaded.songs,
            currentTrackId = highlight.trackId,
            isPlaying = highlight.isPlaying,
            message = extraState.message,
            deleted = extraState.deleted,
            isDeleting = extraState.isDeleting,
            deleteError = extraState.deleteError,
            isSaving = extraState.isSaving,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlaylistDetailUiState(),
    )

    fun retry() {
        loadAttempt.update { it + 1 }
    }

    fun playAll() {
        val tracks = uiState.value.playlist?.tracks.orEmpty()
        if (tracks.isNotEmpty()) playbackController.playPlaylist(playlistId, tracks, 0)
    }

    fun playAt(index: Int) {
        val tracks = uiState.value.playlist?.tracks.orEmpty()
        if (index in tracks.indices) playbackController.playPlaylist(playlistId, tracks, index)
    }

    fun addSongs(songs: List<TrackWithAlbum>) {
        if (songs.isEmpty()) return
        viewModelScope.launch {
            try {
                playlistRepository.appendGrouped(playlistId, songs, emptyList())
                extra.update { it.copy(message = "已添加 ${songs.size} 首歌曲") }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                extra.update { it.copy(message = "添加失败：${error.message ?: "未知错误"}") }
            }
        }
    }

    /** 歌单详情编辑结束保存：整体替换歌曲顺序与分组（重复曲目由仓储去重）。 */
    fun saveEdited(
        songs: List<TrackWithAlbum>,
        groupIds: List<String?>,
        onSaved: () -> Unit = {},
    ) {
        if (extra.value.isSaving) return
        val playlist = uiState.value.playlist ?: return
        val removed = songs.size - alignGroupedSongs(songs, groupIds).size
        extra.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                playlistRepository.saveGrouped(
                    id = playlistId,
                    name = playlist.playlist.name,
                    songs = songs,
                    groupIds = groupIds,
                )
                extra.update {
                    it.copy(
                        message = if (removed > 0) {
                            "已保存，重复歌曲已去除 $removed 首"
                        } else {
                            "歌单已保存"
                        },
                    )
                }
                onSaved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                extra.update { it.copy(message = "保存失败：${error.message ?: "未知错误"}") }
            } finally {
                extra.update { it.copy(isSaving = false) }
            }
        }
    }

    fun removeSong(trackUid: String) {
        viewModelScope.launch {
            try {
                playlistRepository.removeSong(playlistId, trackUid)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                extra.update { it.copy(message = error.message ?: "移出歌曲失败，请重试。") }
            }
        }
    }

    fun renamePlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching { playlistRepository.renamePlaylist(playlistId, trimmed) }
                .onSuccess { extra.update { it.copy(message = "歌单已重命名") } }
                .onFailure { error -> extra.update { it.copy(message = error.message ?: "重命名失败") } }
        }
    }

    fun deletePlaylist() {
        if (extra.value.isDeleting) return
        extra.update { it.copy(isDeleting = true, deleteError = null) }
        viewModelScope.launch {
            try {
                playlistRepository.deletePlaylist(playlistId)
                extra.update { it.copy(deleted = true) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                extra.update { it.copy(deleteError = error.message ?: "删除失败，请重试。") }
            } finally {
                extra.update { it.copy(isDeleting = false) }
            }
        }
    }

    fun dismissDeleteError() {
        extra.update { it.copy(deleteError = null) }
    }

    fun consumeMessage() {
        extra.update { it.copy(message = null) }
    }
}
