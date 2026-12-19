package com.wonderlandkid.biliaudio.ui.album

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track

enum class PreviewEdge { HEAD, TAIL }

internal fun List<SegmentDraft>.toTracks(album: Album) = mapIndexed { index, draft ->
    Track(
        uid = draft.uid,
        albumId = album.id,
        index = index,
        title = draft.title.trim().ifBlank { "曲目 ${index + 1}" },
        startMs = draft.startMs,
        endMs = getOrNull(index + 1)?.startMs ?: album.durationMs,
    )
}

// 由播放器直接裁剪边界，避免进度轮询晚停而漏出下一首。
internal fun Track.boundary(edge: PreviewEdge, duration: Long): Track = when (edge) {
    PreviewEdge.HEAD -> copy(startMs = (startMs - 5000).coerceAtLeast(0),
        endMs = (startMs + 5000).coerceAtMost(duration))
    PreviewEdge.TAIL -> copy(startMs = (endMs - 8000).coerceAtLeast(startMs))
}
