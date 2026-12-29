package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum

/** 输入只描述用户选了什么。加载期间可改变播放意图，因此在提交前才计算是否续记统计。 */
internal sealed class QueueRequest(val key: String) {
    class Album(val id: Long, val index: Int = 0, val trackId: Long? = null) : QueueRequest("album:$id")
    class Discography(name: String, val albums: List<com.wonderlandkid.biliaudio.data.model.Album>) :
        QueueRequest("discography:$name")
    class Songs(key: String, val songs: List<TrackWithAlbum>, val index: Int) : QueueRequest(key)
    class Resume(val saved: Bookmark, val selectedItemId: String? = null) : QueueRequest(saved.key)

    fun plan(queue: PlaybackQueue, play: Boolean): QueuePlan {
        check(key == queue.contextKey && queue.entries.isNotEmpty())
        fun at(index: Int) = QueuePlan(queue, QueueTarget(index.coerceIn(queue.entries.indices), 0))
        fun selected(index: Int): QueuePlan {
            require(index >= 0) { "歌曲不存在或已被删除" }
            return at(index)
        }
        return when (this) {
            is Discography -> at(0)
            is Songs -> at(index)
            is Album -> if (trackId == null) at(index)
                else selected(queue.entries.indexOfFirst { it.track.id == trackId })
            is Resume -> if (selectedItemId != null) selected(queue.entries.indexOfFirst { it.itemId == selectedItemId })
                else QueuePlan(queue, queue.locate(saved.cursor), restoring = !saved.cursor.completed || !play)
        }
    }
}

internal data class QueuePlan(val queue: PlaybackQueue, val target: QueueTarget, val restoring: Boolean = false)

/** 等待数据库时，旧媒体的回调只能改变实际播放状态，不能改写下一队列的播放意图。 */
internal class PendingSwitch(val key: String?, var play: Boolean) {
    fun project(state: PlaybackState) = state.copy(
        isLoading = true, preparingKey = key.takeIf { play }, playWhenReady = play, error = null,
    )
}
