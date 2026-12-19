package com.wonderlandkid.biliaudio.player.lyrics

import androidx.compose.runtime.Immutable
import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.data.lyrics.lyricsLegacyKey
import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.player.PlaybackState

/**
 * 当前曲歌词的共享状态（播放页与后续桌面歌词共用同一份）。
 *
 * 只有 [CurrentLyricsSession] 会加载、自动匹配和写库；消费者只读 [uiState]，避免两处各自搜索。
 * 数据流与匹配规则见 docs/LYRICS.md；生命周期与验收见 docs/DESKTOP_LYRICS_PLAN.md CP2。
 */
@Immutable
data class LyricsUiState(
    val trackUid: String = "",
    val trackId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val parsed: ParsedLyrics? = null,
    val rawText: String = "",
    val sourceType: LyricSourceType = LyricSourceType.NONE,
    val sourceName: String = "",
    val localSourceName: String? = null,
    val prefersOnline: Boolean = false,
    val isManual: Boolean = false,
    val delayMs: Long = 0L,
    val suppressed: Boolean = false,
    val candidates: List<OnlineLyricCandidate> = emptyList(),
    val selectedCandidateId: Long? = null,
    val recommendedCandidateId: Long? = null,
    val candidateFormats: Map<Long, String> = emptyMap(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
)

/** 歌词时间推进所需的播放状态（不含解析结果，避免进度 tick 触发歌词重建）。 */
@Immutable
data class LyricsPlaybackState(
    val trackUid: String = "",
    val trackId: Long = 0L,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val trackDurationMs: Long = 0L,
    /** 与播放位置一起发布的离散事件序号；变化时歌词时钟允许直接回退重锚。 */
    val positionDiscontinuitySeq: Long = 0L,
)

/**
 * 当前曲目的完整身份：`Track.uid` 为空时存储键会回退到 `album:<id>`，
 * 因此迟到结果必须比对整个 key（含 trackId/startMs），不能只看存储键。
 */
internal data class LyricsTrackKey(
    val uid: String,
    val legacyUid: String?,
    val trackId: Long,
    val startMs: Long,
    val title: String,
    val artist: String,
    val albumTitle: String,
    val durationMs: Long,
) {
    val isLive: Boolean get() = LyricsMatcher.isLive(title) || LyricsMatcher.isLive(albumTitle)
}

/** 从播放状态生成当前歌词身份；队列项提供展示用艺术家/专辑。 */
internal fun PlaybackState.toLyricsTrackKey(): LyricsTrackKey {
    val track = currentTrack.takeIf { previewOwner == null }
    val entry = queue.getOrNull(currentIndex)
    return LyricsTrackKey(
        uid = track?.lyricsOwnKey().orEmpty(),
        legacyUid = track?.lyricsLegacyKey(),
        trackId = track?.id ?: 0L,
        startMs = track?.startMs ?: 0L,
        title = track?.title.orEmpty(),
        artist = entry?.artist?.takeIf { it.isNotBlank() } ?: entry?.albumTitle.orEmpty(),
        albumTitle = entry?.albumTitle.orEmpty(),
        durationMs = track?.durationMs?.takeIf { it > 0L } ?: trackDurationMs,
    )
}

/** 歌词状态与播放状态是否属于同一曲目（不同曲目即使位置/播放标志相同也不能配对）。 */
internal fun LyricsUiState.matchesPlayback(playback: LyricsPlaybackState): Boolean =
    trackId != 0L && trackId == playback.trackId

internal fun PlaybackState.toLyricsPlaybackState(): LyricsPlaybackState =
    LyricsPlaybackState(
        trackUid = currentTrack?.lyricsOwnKey().orEmpty(),
        trackId = currentTrack?.id ?: 0L,
        isPlaying = isPlaying,
        isLoading = isLoading,
        positionMs = positionMs,
        trackDurationMs = trackDurationMs,
        positionDiscontinuitySeq = positionDiscontinuitySeq,
    )

/**
 * 本地导入发起时的目标快照：文件选择/读取期间切歌时，用它判断是否还允许写入。
 * UI 只负责持有并原样传回，不读取内部字段。
 */
class LyricsImportTarget internal constructor(
    internal val key: LyricsTrackKey,
    internal val delayMs: Long,
)
