package com.wonderlandkid.biliaudio.player

/** 冷启动会话恢复到现有队列时的匹配与定位规则（纯逻辑）。 */
internal object PlaybackRestore {
    private const val END_RESET_WINDOW_MS = 500L

    /** 优先 trackId，其次 startMs（重新分割后 id 会变），最后 index。 */
    fun resolveIndex(entries: List<QueueEntry>, session: PlaybackSession): Int =
        entries.indexOfFirst { it.track.id == session.trackId }.takeIf { it >= 0 }
            ?: entries.indexOfFirst { it.track.startMs == session.trackStartMs }.takeIf { it >= 0 }
            ?: entries.indexOfFirst { it.track.index == session.trackIndex }.takeIf { it >= 0 }
            ?: 0

    /** 上次停在结尾附近时从头开始，避免一恢复就是播放结束状态。 */
    fun resolvePositionMs(entry: QueueEntry, session: PlaybackSession): Long {
        val duration = entry.durationMs.coerceAtLeast(0L)
        return if (duration > 0L && session.positionMs >= duration - END_RESET_WINDOW_MS) 0L
        else session.positionMs.coerceIn(0L, duration)
    }
}

internal fun PlaybackState.nextPlaybackMode(): PlaybackState {
    val next = playbackMode.next()
    val repeat = when (next) {
        PlaybackMode.LOOP_ALL -> RepeatMode.ALL
        PlaybackMode.LOOP_ONE -> RepeatMode.ONE
        PlaybackMode.SHUFFLE, PlaybackMode.SEQUENTIAL -> RepeatMode.OFF
    }
    return copy(repeatMode = repeat, shuffle = next == PlaybackMode.SHUFFLE)
}

internal fun PlaybackState.sessionAt(nowMs: Long): PlaybackSession? {
    if (previewOwner != null || queue.isEmpty()) return null
    val track = currentTrack ?: return null
    return PlaybackSession(
        albumId = currentAlbumId ?: return null,
        trackId = track.id,
        trackStartMs = track.startMs,
        trackIndex = track.index,
        positionMs = positionMs.coerceAtLeast(0L),
        repeatMode = repeatMode,
        shuffle = shuffle,
        savedAtEpochMs = nowMs,
    )
}
