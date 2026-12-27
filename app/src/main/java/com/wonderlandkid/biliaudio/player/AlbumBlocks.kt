package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun String.isDiscography() = startsWith("discography:")
internal fun newId() = UUID.randomUUID().toString()

// 只在旧队列和首次从无分组信息的来源播放时推断。编辑后的空组号明确表示散曲。
internal fun markCompleteAlbums(entries: List<QueueEntry>, library: List<TrackWithAlbum>): List<QueueEntry> {
    val expected = library.groupBy({ it.album.id }, { it.track.uid })
    val result = entries.toMutableList()
    var start = 0
    while (start < entries.size) {
        val id = entries[start].albumId
        var end = start + 1
        while (end < entries.size && entries[end].albumId == id) end++
        if (entries[start].track.id == -id || entries.subList(start, end).map { it.track.uid } == expected[id]) {
            for (i in start until end) result[i] = entries[i].copy(groupId = "album:$id:$start")
        }
        start = end
    }
    return result
}

@Serializable
internal data class StoredItem(
    val uid: String, val id: String = uid, val group: String? = null, val priority: Boolean = false,
)

internal fun decodeOrder(raw: String): List<StoredItem> =
    runCatching { Json.decodeFromString<List<StoredItem>>(raw) }
        .getOrElse { Json.decodeFromString<List<String>>(raw).map { StoredItem(it) } }

internal fun PlaybackQueue.order() =
    if (!edited && contextKey.startsWith("album:")) emptyList()
    else entries.map { StoredItem(it.track.uid, it.itemId, it.groupId, it.priority) }

internal fun PlaybackQueue.covers() = entries.asSequence().distinctBy { it.albumId }.take(4).toList()

internal fun PlaybackQueue.added(songs: List<TrackWithAlbum>, grouped: Boolean, after: Int?): PlaybackQueue {
    val group = if (grouped) newId() else null
    val additions = PlaybackMapping.buildQueueEntries(songs).map {
        it.copy(itemId = newId(), groupId = group, priority = after != null)
    }
    val result = entries.toMutableList()
    result.addAll(after?.plus(1) ?: result.size, additions)
    return copy(entries = result, albums = albums + songs.associate { it.album.id to it.album }, edited = true)
}

internal fun PlaybackQueue.successorOf(state: PlaybackState): Int? {
    val positions = entries.withIndex().associate { it.value.itemId to it.index }
    return state.queue.drop(state.currentIndex + 1).firstNotNullOfOrNull { positions[it.itemId] }
}
