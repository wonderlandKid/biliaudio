package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum

internal fun String.isDiscography() = startsWith("discography:")

// 仅连续且与曲库原序完全一致的专辑可以折叠，不改变歌单顺序。
internal fun markCompleteAlbums(entries: List<QueueEntry>, library: List<TrackWithAlbum>): List<QueueEntry> {
    val expected = library.groupBy({ it.album.id }, { it.track.uid })
    val complete = entries.groupBy { it.albumId }.filter { (id, tracks) ->
        tracks.singleOrNull()?.track?.id == -id || tracks.map { it.track.uid } == expected[id]
    }
    return entries.mapIndexed { index, entry ->
        val size = complete[entry.albumId]?.size ?: return@mapIndexed entry
        if (entries.getOrNull(index - 1)?.albumId != entry.albumId &&
            (index until index + size).all { entries.getOrNull(it)?.albumId == entry.albumId }
        ) entry.copy(completeAlbumSize = size) else entry
    }
}

internal data class AlbumMove(val start: Int, val end: Int, val destination: Int) {
    fun applyTo(queue: List<QueueEntry>) = queue.toMutableList().apply {
        subList(start, end).clear()
        addAll(destination, queue.subList(start, end))
    }
}

internal fun albumMove(queue: List<QueueEntry>, albumId: Long, direction: Int): AlbumMove? {
    val start = queue.indexOfFirst { it.albumId == albumId }
    val count = queue.getOrNull(start)?.completeAlbumSize ?: return null
    if (count == 0) return null
    val end = start + count
    val destination = when (direction) {
        -1 -> (start - 1 downTo 0).firstOrNull { it + queue[it].completeAlbumSize == start }
        1 -> queue.getOrNull(end)?.completeAlbumSize?.takeIf { it > 0 }?.plus(start)
        else -> null
    } ?: return null
    return AlbumMove(start, end, destination)
}
