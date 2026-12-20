package com.wonderlandkid.biliaudio.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackPlayStat
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.highlights
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class AlbumListeningUi(
    val album: Album,
    val listenedMs: Long,
)

data class TrackPlayUi(
    val song: TrackWithAlbum,
    val playCount: Int,
    val listenedMs: Long,
)

data class StatsUiState(
    val isLoading: Boolean = true,
    val albumStats: List<AlbumListeningUi> = emptyList(),
    val trackStats: List<TrackPlayUi> = emptyList(),
    val totalListenedMs: Long = 0L,
    val totalPlayCount: Int = 0,
    val currentTrackId: Long? = null,
    val isPlaying: Boolean = false,
)

class StatsViewModel(
    albumRepository: AlbumRepository,
    statsRepository: PlaybackStatsRepository,
    private val playbackController: PlaybackController,
) : ViewModel() {

    private val rankings = combine(
        albumRepository.albums,
        albumRepository.songs,
        statsRepository.observeAlbumListening(Int.MAX_VALUE),
        statsRepository.observeTrackPlayCounts(Int.MAX_VALUE),
    ) { albums, songs, albumStats, trackStats ->
        val albumsById = albums.associateBy { it.id }
        val albumUi = albumStats.mapNotNull { stat ->
            albumsById[stat.albumId]?.let { AlbumListeningUi(it, stat.listenedMs) }
        }
        val trackUi = rankedTracks(trackStats, songs, albumsById)
        StatsUiState(
            isLoading = false,
            albumStats = albumUi,
            trackStats = trackUi,
            totalListenedMs = albumUi.sumOf { it.listenedMs },
            totalPlayCount = trackUi.sumOf { it.playCount },
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<StatsUiState> = combine(
        rankings, playbackController.state.highlights(),
    ) { stats, highlight ->
        stats.copy(currentTrackId = highlight.trackId, isPlaying = highlight.isPlaying)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StatsUiState(),
    )

    /** 统计页点歌与音乐库一致：播放所属专辑，并从这首歌开始。 */
    fun playSong(song: TrackWithAlbum) {
        if (song.track.id > 0L) {
            playbackController.playTrack(albumId = song.album.id, trackId = song.track.id)
        } else {
            // 未分割专辑的虚拟整张曲目
            playbackController.playAlbum(song.album.id)
        }
    }
}

internal fun rankedTracks(
    stats: List<TrackPlayStat>,
    songs: List<TrackWithAlbum>,
    albumsById: Map<Long, Album>,
): List<TrackPlayUi> {
    val byUid = songs.associateBy { it.track.uid }
    return stats.mapNotNull { stat ->
        val song = byUid[stat.trackUid] ?: run {
            if (stat.trackUid != "album:${stat.albumId}") return@mapNotNull null
            val album = albumsById[stat.albumId] ?: return@mapNotNull null
            TrackWithAlbum(album.wholeAlbumTrack(), album)
        }
        TrackPlayUi(song, stat.playCount, stat.listenedMs)
    }
}
