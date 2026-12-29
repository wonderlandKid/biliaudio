package com.wonderlandkid.biliaudio.player

import androidx.compose.runtime.Immutable
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

/**
 * 用户可见的播放模式：随机播放 → 顺序播放（播完停止）→ 列表循环 → 单曲循环。
 */
enum class PlaybackMode {
    /** 随机播放（队列洗牌，播完停止）。 */
    SHUFFLE,
    /** 顺序播放：按队列顺序，播到最后一首停止。 */
    SEQUENTIAL,
    /** 列表循环。 */
    LOOP_ALL,
    /** 单曲循环。 */
    LOOP_ONE,
    ;

    /** 下一个模式（按产品顺序循环）。 */
    fun next(): PlaybackMode = when (this) {
        SHUFFLE -> SEQUENTIAL
        SEQUENTIAL -> LOOP_ALL
        LOOP_ALL -> LOOP_ONE
        LOOP_ONE -> SHUFFLE
    }
}

/** 队列中的一首（已带上展示所需的专辑信息，避免 UI 反复查库）。 */
@Immutable
data class QueueEntry(
    val track: Track,
    val albumId: Long,
    val albumTitle: String,
    val artist: String,
    val coverUrl: String,
    /** 用户自定义封面（本机文件绝对路径），null 时使用 [coverUrl] */
    val coverLocalPath: String? = null,
    val albumDurationMs: Long,
    val isLocalAlbum: Boolean = false,
    val itemId: String = track.uid,
    val priority: Boolean = false,
) {
    val durationMs: Long get() = track.durationMs
}

enum class PlaybackAudioSource(val label: String) {
    LOCAL("本地缓存"),
    ONLINE("在线播放"),
}

@Immutable
data class AudioLabel(val codec: String?, val kbps: Int?)

@Immutable
data class PlaybackState(
    val previewOwner: String? = null,
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    /** 当前歌曲内进度 */
    val positionMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val error: String? = null,
    val audioSource: PlaybackAudioSource? = null,
    /** 播放器位置离散事件序号（seek、循环回起点等）；供歌词时钟区分主动跳转与采样抖动。 */
    val positionDiscontinuitySeq: Long = 0L,
    /** 缓冲时保留用户的播放意图，实际播放与统计仍看 isPlaying。 */
    val playWhenReady: Boolean = false,
    /** 队列身份与播放意图同时发布，避免用歌单内当前曲目的专辑推断来源。 */
    val queueKey: String? = null,
    val preparingKey: String? = null,
    val audioLabel: AudioLabel? = null,
) {
    // 队列切换、恢复和元数据更新后，曲目与时间始终来自同一条目。
    val currentEntry = queue.getOrNull(currentIndex)
    val currentTrack = currentEntry?.track
    val currentAlbumId = currentEntry?.albumId
    val trackDurationMs: Long get() = currentEntry?.durationMs ?: 0L
    val albumPositionMs: Long
        get() = currentTrack?.let { PlaybackMapping.trackPositionToAlbumPosition(it, positionMs) } ?: 0L

    val showPause: Boolean get() = isPlaying || (isLoading && playWhenReady && error == null)

    /** 由 shuffle/repeat 组合推导的统一播放模式（UI 用）。 */
    val playbackMode: PlaybackMode
        get() = when {
            shuffle -> PlaybackMode.SHUFFLE
            repeatMode == RepeatMode.ONE -> PlaybackMode.LOOP_ONE
            repeatMode == RepeatMode.ALL -> PlaybackMode.LOOP_ALL
            else -> PlaybackMode.SEQUENTIAL
        }
}

/**
 * 播放控制入口（UI 只依赖此接口）。由 PlaybackEngine 实现，后台服务共享同一播放器。
 */
interface PlaybackController {
    val sessions: StateFlow<List<QueueSummary>>
    fun switchSession(key: String)
    fun resumeSession(key: String)
    fun removeSession(key: String)

    /** 确认框打开期间若切换过队列，不执行过期的清理请求。 */
    fun clearOtherSessions(keep: String) {
        val snapshot = sessions.value
        if (snapshot.none { it.active && it.key == keep }) return
        snapshot.filterNot { it.active }.forEach { removeSession(it.key) }
    }

    val state: StateFlow<PlaybackState>

    /** 播放整张专辑（队列 = 该专辑全部分曲）。 */
    fun playAlbum(albumId: Long, startTrackIndex: Int = 0)

    /** 播放专辑内某一首（队列 = 该专辑，定位到该曲）。 */
    fun playTrack(albumId: Long, trackId: Long)

    /** 播放任意歌曲列表（如搜索结果），跨专辑时会逐张解析。 */
    fun playSongs(songs: List<TrackWithAlbum>, startIndex: Int)

    fun playArtistAlbums(name: String, albums: List<Album>)
    fun editQueue(expected: List<QueueEntry>, entries: List<QueueEntry>)
    suspend fun addMusic(key: String?, name: String, songs: List<TrackWithAlbum>, next: Boolean): Boolean
    fun renameQueue(key: String, name: String)

    fun playPlaylist(playlistId: Long, songs: List<TrackWithAlbum>, startIndex: Int) = playSongs(songs, startIndex)

    /**
     * 播放调用方已经洗好的歌曲列表（歌手页「随机播放」）。
     * 随机模式下按传入顺序遍历，避免 Media3 二次洗牌；普通队列仍使用默认随机策略。
     */
    fun playShuffledSongs(songs: List<TrackWithAlbum>, startIndex: Int = 0) {
        playSongs(songs, startIndex)
    }

    fun updateQueuedAlbumInfo(albumId: Long, title: String, artist: String)

    fun switchAudioSource(source: PlaybackAudioSource) {}
    fun togglePlayPause()
    fun play()
    fun pause()
    fun next()
    fun previous()

    /** 跳转到当前歌曲内的进度。 */
    fun seekToTrackPosition(positionMs: Long)

    /** 从专辑绝对时间启动试听，允许尚未保存的分割点。 */
    fun previewDraft(draft: DraftPlayback)
    fun finishPreview(owner: String, saved: Boolean)

    /** 跳转到队列第 [index] 首（播放列表面板点选用）。 */
    fun jumpToQueueIndex(index: Int)

    /** 合并后的播放模式按钮：随机 → 顺序 → 列表循环 → 单曲循环 → 随机。 */
    fun cyclePlaybackMode()

    fun dismissError()
}
