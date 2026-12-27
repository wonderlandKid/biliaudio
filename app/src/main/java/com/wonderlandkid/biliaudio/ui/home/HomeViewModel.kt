package com.wonderlandkid.biliaudio.ui.home

import com.wonderlandkid.biliaudio.ui.stats.AlbumListeningUi
import com.wonderlandkid.biliaudio.ui.stats.TrackPlayUi
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.ui.stats.rankedTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.AuthRepository
import com.wonderlandkid.biliaudio.data.repository.AuthState
import com.wonderlandkid.biliaudio.data.repository.PlaybackStatsRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 发现页 UI 状态。
 *
 * 结构：头图 + 未登录提示 + 四个“只露前四”的听歌区块：
 * 随机专辑 / 我的歌单 / 听歌统计 / 最近播放。
 */
@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    /** 随机专辑（最多 4 张） */
    val randomAlbums: List<Album> = emptyList(),
    /** 我的歌单预览（最多 4 个） */
    val playlists: List<Playlist> = emptyList(),
    val playlistCount: Int = 0,
    /** 听歌统计预览：按专辑累计时长取前 4 */
    val statsAlbums: List<AlbumListeningUi> = emptyList(),
    /** 听歌统计预览：按歌曲播放次数取前 4 */
    val statsTracks: List<TrackPlayUi> = emptyList(),
    /** 发现页听歌统计预览的展示口径（持久化） */
    val statsMode: HomeStatsMode = HomeStatsMode.ALBUM_LISTEN_TIME,
    /** 最近播放预览（最多 4 张，详情页展示 10 张） */
    val recentAlbums: List<Album> = emptyList(),
    val isLoggedIn: Boolean = false,
    val errorMessage: String? = null,
)

/** 发现页 ViewModel：组合专辑/歌曲/最近/歌单/统计/登录态。 */
class HomeViewModel(
    albumRepository: AlbumRepository,
    authRepository: AuthRepository,
    playlistRepository: PlaylistRepository,
    statsRepository: PlaybackStatsRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val shuffleTick = MutableStateFlow(0)

    /** 每次换一批或专辑列表变化时，用稳定随机序抽样 4 张。 */
    private val randomAlbumsFlow = combine(albumRepository.albums, shuffleTick) { albums, tick ->
        if (albums.size <= HOME_SECTION_LIMIT) {
            albums
        } else {
            val seed = tick.toLong() * 1_000_003L + albums.size.toLong() * 31L
            albums.shuffled(Random(seed)).take(HOME_SECTION_LIMIT)
        }
    }

    private val statsAlbumsFlow = combine(
        statsRepository.observeAlbumListening(HOME_SECTION_LIMIT),
        albumRepository.albums,
    ) { stats, albums ->
        val albumsById = albums.associateBy { it.id }
        stats.mapNotNull { stat ->
            albumsById[stat.albumId]?.let { AlbumListeningUi(it, stat.listenedMs) }
        }.take(HOME_SECTION_LIMIT)
    }

    private val statsTracksFlow = combine(
        statsRepository.observeTrackPlayCounts(HOME_SECTION_LIMIT),
        albumRepository.songs,
        albumRepository.albums,
    ) { stats, songs, albums ->
        rankedTracks(stats, songs, albums.associateBy { it.id })
    }.flowOn(Dispatchers.Default)

    private val statsModeFlow = settingsRepository.settings
        .map { it.homeStatsMode }
        .distinctUntilChanged()

    val uiState: StateFlow<HomeUiState> = run {
        val baseFlow = combine(
            albumRepository.recentAlbums,
            randomAlbumsFlow,
            authRepository.authState,
            playlistRepository.playlists,
        ) { recentAlbums, randomAlbums, authState, playlists ->
            HomeUiState(
                recentAlbums = recentAlbums.take(HOME_SECTION_LIMIT),
                randomAlbums = randomAlbums,
                playlistCount = playlists.size,
                isLoggedIn = authState is AuthState.LoggedIn,
                playlists = playlists.take(HOME_SECTION_LIMIT),
            )
        }

        combine(
            baseFlow,
            statsAlbumsFlow,
            statsTracksFlow,
            statsModeFlow,
        ) { base, statsAlbums, statsTracks, statsMode ->
            base.copy(
                isLoading = false,
                statsAlbums = statsAlbums,
                statsTracks = statsTracks,
                statsMode = statsMode,
            )
        }
            .catch { throwable ->
                emit(
                    HomeUiState(
                        isLoading = false,
                        errorMessage = throwable.message ?: "音乐库加载失败，请稍后重试",
                    ),
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = HomeUiState(),
            )
    }

    /** 随机专辑：换一批。 */
    fun shuffleRandomAlbums() {
        shuffleTick.update { it + 1 }
    }

    /** 发现页听歌统计预览：切换专辑时长 / 歌曲次数，并持久化。 */
    fun setHomeStatsMode(mode: HomeStatsMode) {
        if (uiState.value.statsMode == mode) return
        viewModelScope.launch {
            runCatching { settingsRepository.setHomeStatsMode(mode) }
        }
    }

    private companion object {
        const val HOME_SECTION_LIMIT = 4
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
