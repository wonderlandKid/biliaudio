package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal fun String.isDiscography() = startsWith("discography:")
internal fun newId() = UUID.randomUUID().toString()

// group 只用于兼容旧书签，恢复时忽略。
@Serializable
internal data class StoredItem(
    val uid: String, val id: String = uid, val group: String? = null, val priority: Boolean = false,
)

internal fun decodeOrder(raw: String): List<StoredItem> =
    runCatching { Json.decodeFromString<List<StoredItem>>(raw) }
        .getOrElse { Json.decodeFromString<List<String>>(raw).map { StoredItem(it) } }

internal fun PlaybackQueue.order() =
    if (!edited && contextKey.startsWith("album:")) emptyList()
    else entries.map { StoredItem(it.track.uid, it.itemId, priority = it.priority) }

internal fun PlaybackQueue.covers() = entries.asSequence().distinctBy { it.albumId }.take(4).toList()

internal fun PlaybackQueue.added(songs: List<TrackWithAlbum>, after: Int?): PlaybackQueue {
    val additions = PlaybackMapping.buildQueueEntries(songs).map {
        it.copy(itemId = newId(), priority = after != null)
    }
    val result = entries.toMutableList()
    result.addAll(after?.plus(1) ?: result.size, additions)
    return copy(entries = result, albums = albums + songs.associate { it.album.id to it.album }, edited = true)
}

internal fun PlaybackQueue.successorOf(state: PlaybackState): Int? {
    val positions = entries.withIndex().associate { it.value.itemId to it.index }
    return state.queue.drop(state.currentIndex + 1).firstNotNullOfOrNull { positions[it.itemId] }
}
