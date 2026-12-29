package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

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
    require(index in entries.indices)
    return PlaybackState(
        previewOwner = previewOwner,
        queueKey = contextKey.takeIf { previewOwner == null },
        positionDiscontinuitySeq = discontinuityCount,
        queue = entries,
        currentIndex = index,
        isPlaying = isPlaying,
        isLoading = isLoading,
        playWhenReady = playWhenReady,
        positionMs = positionMs,
        repeatMode = repeatMode,
        shuffle = shuffle,
    )
}

/** 同一分 P 的分曲共享整段文件，估算码率时分子和分母必须覆盖相同范围。 */
internal fun QueueEntry.audioLabel(mime: String?, averageBps: Int, bytes: Long): AudioLabel? {
    val codec = when (mime) {
        "audio/flac" -> "FLAC"
        "audio/mp4a-latm", "audio/aac" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/raw" -> "PCM"
        "audio/alac" -> "ALAC"
        else -> null
    }
    val lengthMs = if (isLocalAlbum || track.hasOwnSource) durationMs else albumDurationMs
    val kbps = when {
        averageBps > 0 -> averageBps / 1000.0
        bytes > 0 && lengthMs > 0 -> bytes * 8.0 / lengthMs
        else -> null
    }
    return if (codec == null && kbps == null) null else AudioLabel(codec, kbps?.roundToInt())
}
