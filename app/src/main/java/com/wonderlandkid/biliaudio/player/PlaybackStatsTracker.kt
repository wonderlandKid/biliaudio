package com.wonderlandkid.biliaudio.player

import android.os.SystemClock
import android.util.Log
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 播放统计与「最近播放」记录的唯一所有者。
 *
 * 收听时长按真实 tick 间隔累计、满 5 秒批量落库；异步写入复用引擎注入的 [scope]。
 * 预览期短路、同曲去重与清理边界集中在这里，播放引擎只负责触发。
 */
internal class PlaybackStatsTracker(
    private val scope: CoroutineScope,
    private val isPreviewing: () -> Boolean,
    private val onTrackPlayed: suspend (albumId: Long, trackId: Long) -> Unit,
    private val onTrackStarted: suspend (albumId: Long, trackUid: String) -> Unit,
    private val onListeningTime: suspend (albumId: Long, trackUid: String, deltaMs: Long) -> Unit,
    private val elapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() },
) {

    companion object {
        private const val TAG = "Play"

        /** 收听时长先内存累计，每累计约 5 秒落库一次，避免每 250ms 写 DB。 */
        private const val STATS_FLUSH_MS = 5_000L

        /** 与引擎 250ms 进度 tick 对应；单次累计最多计 4 个 tick，避免休眠后突增。 */
        private const val MAX_TICK_DELTA_MS = 1_000L
    }

    /** 最近一次记录“播放中”的曲目，避免同一首歌重复累加播放次数。 */
    private var lastRecordedTrackId: Long? = null

    private var listeningTrackUid: String? = null
    private var listeningAlbumId: Long? = null
    private var pendingListeningMs = 0L
    private var lastTickAtMs = 0L

    fun seedRestoredTrack(trackId: Long) {
        lastRecordedTrackId = trackId
    }

    fun resetRecordedTrack(restoringTrackId: Long?) {
        lastRecordedTrackId = restoringTrackId
    }

    /** 新队列：先落库旧曲累计，再清空收听时长身份与节流锚点。 */
    fun resetListeningStats() {
        flushListeningStats()
        listeningTrackUid = null
        listeningAlbumId = null
        pendingListeningMs = 0L
        lastTickAtMs = 0L
    }

    /** 切歌：先落库旧曲再清身份与锚点；pending 由 flush 清零，保持既有清理边界。 */
    fun onItemTransition() {
        flushListeningStats()
        listeningTrackUid = null
        listeningAlbumId = null
        lastTickAtMs = 0L
    }

    fun resetTickAnchor() {
        lastTickAtMs = 0L
    }

    /** 按真实经过时间累计当前曲目收听时长；每 5 秒落库一次。 */
    fun accumulateListeningStats(currentEntry: () -> QueueEntry?) {
        if (isPreviewing()) return
        val entry = currentEntry() ?: return
        val uid = statsUidOf(entry)
        val now = elapsedRealtime()
        val last = lastTickAtMs
        if (listeningTrackUid != uid || listeningAlbumId != entry.albumId) {
            flushListeningStats()
            listeningTrackUid = uid
            listeningAlbumId = entry.albumId
            pendingListeningMs = 0L
        }
        lastTickAtMs = now
        if (last <= 0L) return
        val delta = (now - last).coerceIn(0L, MAX_TICK_DELTA_MS)
        pendingListeningMs += delta
        if (pendingListeningMs >= STATS_FLUSH_MS) flushListeningStats()
    }

    /** 把内存里累计的收听时长异步落库；清空 pending。 */
    fun flushListeningStats() {
        val uid = listeningTrackUid ?: return
        val albumId = listeningAlbumId ?: return
        val delta = pendingListeningMs
        pendingListeningMs = 0L
        if (delta <= 0L) return
        scope.launch {
            runCatching { onListeningTime(albumId, uid, delta) }
                .onFailure {
                    Diag.log("Stats", "addListeningTime FAILED album=$albumId delta=${delta}ms", it)
                    Log.w(TAG, "写入收听时长失败", it)
                }
        }
    }

    /** 记录最近播放（同一首歌在一次会话内只记一次，避免重复累加）。 */
    fun recordPlayed(entry: QueueEntry?) {
        if (isPreviewing()) return
        if (entry == null || entry.track.id == lastRecordedTrackId) return
        lastRecordedTrackId = entry.track.id
        val trackUid = statsUidOf(entry)
        scope.launch {
            runCatching {
                onTrackPlayed(entry.albumId, entry.track.id)
                onTrackStarted(entry.albumId, trackUid)
            }.onFailure {
                Diag.log("Stats", "recordPlayed FAILED album=${entry.albumId} track=${entry.track.id}", it)
                Log.w(TAG, "记录播放统计失败", it)
            }
        }
    }

    /** 统计用的稳定 uid：未分割专辑的虚拟曲目用 album:<id>。 */
    private fun statsUidOf(entry: QueueEntry): String =
        entry.track.uid.ifBlank { "album:${entry.albumId}" }
}
