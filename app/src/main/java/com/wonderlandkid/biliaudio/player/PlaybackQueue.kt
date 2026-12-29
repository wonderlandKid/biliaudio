package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album

/** 试听与恢复按整体保存。预洗牌顺序和响度策略都属于这一次队列。 */
internal data class PlaybackQueue(
    val entries: List<QueueEntry>,
    val albums: Map<Long, Album>,
    val contextKey: String,
    val preShuffled: Boolean = false,
    val title: String = entries.firstOrNull()?.albumTitle.orEmpty(),
    val edited: Boolean = false,
    // 曲库原序只随队列驻留内存，拖动、插播和随机播放均不改变它。
    val albumOrder: Map<Long, List<String>> = emptyMap(),
) {
    constructor(album: Album, entries: List<QueueEntry>) :
        this(entries, mapOf(album.id to album), "album:${album.id}",
            albumOrder = mapOf(album.id to entries.map { it.track.uid }))

    fun renameAlbum(id: Long, title: String, artist: String): PlaybackQueue {
        val album = albums[id] ?: return this
        val updated = entries.map { entry ->
            if (entry.albumId != id) entry else entry.copy(
                // 无分曲时整张专辑使用负专辑 ID 作为虚拟曲目。
                track = if (entry.track.id == -id) entry.track.copy(title = title) else entry.track,
                albumTitle = title,
                artist = artist,
            )
        }
        if (updated == entries) return this
        return copy(
            title = if (!edited && contextKey == "album:$id") title else this.title,
            entries = updated,
            albums = albums + (id to album.copy(title = title, artist = artist)),
        )
    }

    companion object {
        val Empty = PlaybackQueue(emptyList(), emptyMap(), "other")
    }
}

internal sealed interface SkipTarget {
    data object Ignore : SkipTarget
    data object Restart : SkipTarget
    data object Shuffled : SkipTarget
    data class Item(val index: Int) : SkipTarget
}

/** 手动切歌时，单曲循环不阻止切到相邻歌曲。随机遍历顺序由播放器维护。 */
internal fun skipTarget(
    index: Int,
    count: Int,
    forward: Boolean,
    positionMs: Long,
    shuffle: Boolean,
    repeatAll: Boolean,
): SkipTarget = when {
    index !in 0 until count -> SkipTarget.Ignore
    !forward && positionMs > 4_000L -> SkipTarget.Restart
    shuffle -> SkipTarget.Shuffled
    forward && index < count - 1 -> SkipTarget.Item(index + 1)
    !forward && index > 0 -> SkipTarget.Item(index - 1)
    repeatAll -> SkipTarget.Item(if (forward) 0 else count - 1)
    else -> SkipTarget.Restart
}
