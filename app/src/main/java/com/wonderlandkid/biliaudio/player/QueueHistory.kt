package com.wonderlandkid.biliaudio.player

import kotlinx.serialization.Serializable

data class QueueSummary(
    val key: String,
    val title: String,
    val entry: QueueEntry,
    val positionMs: Long,
    val active: Boolean,
    val completed: Boolean,
) {
    val isAlbum get() = key.startsWith("album:")
}

@Serializable
internal data class QueueCursor(
    val session: PlaybackSession,
    val uid: String = "",
    val seed: Long = kotlin.random.Random.nextLong(),
    val completed: Boolean = false,
)

internal data class Bookmark(
    val key: String,
    val title: String,
    val entry: QueueEntry,
    val cursor: QueueCursor,
    val slot: Long,
    val recent: Long,
    val order: List<String>,
)

/** 插入顺序用于展示，最近激活序号决定淘汰和冷启动选择。 */
internal class QueueHistory {
    private val records = linkedMapOf<String, Bookmark>()
    val items get() = records.values.toList()
    val latest get() = records.values.maxByOrNull { it.recent }
    operator fun get(key: String) = records[key]
    fun remove(key: String) = records.remove(key)

    fun put(record: Bookmark): String? {
        records[record.key] = record
        if (records.size <= 10) return null
        val oldest = records.values.minBy { it.recent }.key
        records.remove(oldest)
        return oldest
    }
}

internal data class QueueTarget(val index: Int, val positionMs: Long)

internal fun PlaybackQueue.locate(cursor: QueueCursor): QueueTarget {
    val saved = cursor.session
    if (cursor.completed) return QueueTarget(0, 0)
    val index = entries.indexOfFirst {
        if (cursor.uid.isNotEmpty()) it.track.uid == cursor.uid
        else it.albumId == saved.albumId && it.track.id == saved.trackId
    }
    val albumQueue = contextKey.startsWith("album:")
    if (albumQueue && (index < 0 || entries[index].track.startMs != saved.trackStartMs)) {
        val absolute = saved.trackStartMs + saved.positionMs
        val match = entries.indexOfFirst { absolute >= it.track.startMs && absolute < it.track.endMs }
        if (match >= 0) return QueueTarget(match, absolute - entries[match].track.startMs)
    }
    if (index < 0 && !albumQueue) return QueueTarget(0, 0)
    val target = if (index >= 0) index else PlaybackRestore.resolveIndex(entries, saved)
    return QueueTarget(target, PlaybackRestore.resolvePositionMs(entries[target], saved))
}
