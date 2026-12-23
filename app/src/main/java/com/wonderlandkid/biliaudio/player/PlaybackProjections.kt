package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 列表与导航只关心曲目身份和实际播放状态，进度变化不应触发列表重建。 */
internal data class PlaybackHighlight(val trackId: Long?, val albumId: Long?, val isPlaying: Boolean)

internal fun PlaybackState.highlight() = PlaybackHighlight(currentTrack?.id, currentAlbumId, isPlaying)

internal fun Flow<PlaybackState>.highlights(): Flow<PlaybackHighlight> =
    map { it.highlight() }.distinctUntilChanged()

/** 新队列和冷恢复共用同一个索引，避免当前曲目与专辑绝对进度来自不同条目。 */
internal fun PlaybackQueue.initialState(
    index: Int,
    positionMs: Long,
    repeatMode: RepeatMode,
    shuffle: Boolean,
    previewOwner: String? = null,
    discontinuityCount: Long = 0L,
    isPlaying: Boolean = false,
    isLoading: Boolean = false,
    playWhenReady: Boolean = false,
): PlaybackState {
    val entry = entries[index]
    return PlaybackState(
        previewOwner = previewOwner,
        queueKey = contextKey.takeIf { previewOwner == null },
        positionDiscontinuitySeq = discontinuityCount,
        currentTrack = entry.track,
        currentAlbumId = entry.albumId,
        queue = entries,
        currentIndex = index,
        isPlaying = isPlaying,
        isLoading = isLoading,
        playWhenReady = playWhenReady,
        positionMs = positionMs,
        trackDurationMs = entry.durationMs,
        albumPositionMs = entry.track.startMs + positionMs,
        albumDurationMs = entry.albumDurationMs,
        repeatMode = repeatMode,
        shuffle = shuffle,
    )
}
