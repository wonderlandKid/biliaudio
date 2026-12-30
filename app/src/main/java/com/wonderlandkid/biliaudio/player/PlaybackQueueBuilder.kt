package com.wonderlandkid.biliaudio.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.source.ShuffleOrder
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.player.loudness.Normalization
import com.wonderlandkid.biliaudio.player.loudness.Song
import com.wonderlandkid.biliaudio.player.loudness.Ticket
import java.util.concurrent.atomic.AtomicBoolean

/** 音频来源（专辑或分 P）在解析线程与主线程之间共享的可变状态。 */
internal class AudioSource(val album: Album, val localTrackUid: String? = null) {
    val refresh = AtomicBoolean()
    @Volatile var requested: PlaybackAudioSource? = null
    @Volatile var retrySource: PlaybackAudioSource? = null
    @Volatile var opened: PlaybackAudioSource? = null
    /** 当前来源解析出的音轨是否为 Hi-Res FLAC（含缓存元数据）。 */
    @Volatile var openedIsFlac: Boolean = false
    @Volatile var contentBytes: Long = 0
    // 只由主线程记录当前选中音轨，预读和临时缓冲不改写它。
    var label: AudioLabel? = null
}

/** 队列替换预先构建好的 MediaItem、来源表与响度票据。 */
internal class QueueBuild(
    val specs: List<TrackPlaySpec>,
    val sources: Map<Uri, AudioSource>,
    val tickets: Map<String, Ticket>,
    val mediaItems: List<MediaItem>,
)

/** 把队列条目映射为 Media3 媒体项、按来源共享的 URI 与响度票据，不修改播放器状态。 */
internal class PlaybackQueueBuilder(private val normalization: Normalization?) {
    fun build(
        queue: PlaybackQueue,
        generation: Long,
        preview: DraftPlayback?,
    ): QueueBuild {
        val (entries, albums, contextKey) = queue
        val sources = mutableMapOf<Uri, AudioSource>()
        val specs = entries.map { entry ->
            val album = albums.getValue(entry.albumId)
            val track = entry.track
            val source = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
            val localTrackUid = track.uid.takeIf { album.isLocal }
            val sourceKey = localTrackUid ?: source.cid.toString()
            val uri = Uri.parse("biliaudio://queue/$generation/${source.id}/$sourceKey")
            sources.getOrPut(uri) { AudioSource(source, localTrackUid) }
            TrackPlaySpec(entry, uri.toString())
        }
        val plans = normalization?.takeIf { preview == null }
            ?.plans(entries.map { Song(albums.getValue(it.albumId), it.track) }, contextKey, queue.albumOrder)
            .orEmpty()
        val tickets = specs.zip(plans) { spec, ticket -> spec.mediaId to ticket }.toMap()
        val items = specs.map { spec ->
            val localArtworkPath = albums[spec.entry.albumId]?.coverLocalPath
            PlaybackMapping.toMediaItem(spec, localArtworkPath, tickets[spec.mediaId])
        }
        return QueueBuild(specs, sources, tickets, items)
    }
}

/** 队列起始日志只带稳定 id；超长队列截断，避免诊断环形缓冲被单行占满。 */
internal fun queueIdSummary(entries: List<QueueEntry>): String =
    entries.take(QUEUE_LOG_ID_LIMIT).joinToString(",") { it.track.id.toString() } +
        if (entries.size > QUEUE_LOG_ID_LIMIT) ",…(${entries.size})" else ""

/** 诊断用：把队列的分曲裁剪区间压成一行（最多展示 6 个，避免长专辑刷屏）。 */
internal fun clipSummary(specs: List<TrackPlaySpec>, maxItems: Int = 6): String {
    if (specs.isEmpty()) return "[]"
    val shown = specs.take(maxItems).joinToString(",") { "${it.clipStartMs}-${it.clipEndMs}" }
    return if (specs.size > maxItems) "[$shown,…+${specs.size - maxItems}]" else "[$shown]"
}

private const val QUEUE_LOG_ID_LIMIT = 24

// 不替换当前媒体项，否则 ExoPlayer 会重新缓冲并打断当前声音。
internal fun androidx.media3.common.Player.reviseAroundCurrent(old: Int, new: Int, items: List<MediaItem>) {
    fun replace(start: Int, end: Int, target: List<MediaItem>) {
        if (start == end && target.isEmpty()) return
        replaceMediaItems(start, end, target)
    }
    replace(old + 1, mediaItemCount, items.subList(new + 1, items.size))
    replace(0, old, items.subList(0, new))
}

// 洗牌只打散普通条目，插播段始终紧跟指定歌曲。
internal fun PlaybackQueue.shuffleOrder(current: Int, seed: Long): ShuffleOrder {
    if (preShuffled) return ShuffleOrder.UnshuffledShuffleOrder(entries.size)
    val pending = entries.indices.filter { entries[it].priority }
    if (pending.isEmpty()) return ShuffleOrder.DefaultShuffleOrder(entries.size, seed)
    val order = entries.indices.filterNot { entries[it].priority }.toMutableList()
    order.shuffle(kotlin.random.Random(seed))
    val anchor = (current downTo 0).firstOrNull { !entries[it].priority }
    order.addAll(order.indexOf(anchor) + 1, pending)
    return ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), seed)
}
