package com.wonderlandkid.biliaudio.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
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
        entries: List<QueueEntry>,
        albums: Map<Long, Album>,
        generation: Long,
        contextKey: String,
        preview: DraftPlayback?,
    ): QueueBuild {
        val sources = mutableMapOf<Uri, AudioSource>()
        val urls = entries.associate { entry ->
            val album = albums.getValue(entry.albumId)
            val track = entry.track
            val source = if (track.hasOwnSource) album.copy(cid = track.sourceCid, page = track.sourcePage) else album
            val localTrackUid = track.uid.takeIf { album.isLocal }
            val sourceKey = localTrackUid ?: source.cid.toString()
            val uri = Uri.parse("biliaudio://queue/$generation/${source.id}/$sourceKey")
            sources.getOrPut(uri) { AudioSource(source, localTrackUid) }
            track.uid to uri.toString()
        }
        val specs = PlaybackMapping.buildPlaySpecsForTracks(entries, urls)
        val plans = normalization?.takeIf { preview == null }
            ?.Queue(entries.map { Song(albums.getValue(it.albumId), it.track) }, contextKey)
            ?.tickets().orEmpty()
        val tickets = specs.map { it.mediaId }.zip(plans).toMap()
        val items = specs.map { spec ->
            val localArtworkPath = albums[spec.albumId]?.coverLocalPath
            PlaybackMapping.toMediaItem(spec, artworkData = null, localArtworkPath = localArtworkPath)
                .buildUpon().setTag(tickets[spec.mediaId]).build()
        }
        return QueueBuild(specs, sources, tickets, items)
    }
}

/** 顺序模式下相邻曲目下标；无相邻项返回 [C.INDEX_UNSET]，由调用方回到本曲开头。 */
internal fun adjacentQueueIndex(
    currentIndex: Int,
    itemCount: Int,
    repeatAll: Boolean,
    forward: Boolean,
): Int = when {
    forward && currentIndex < itemCount - 1 -> currentIndex + 1
    forward && repeatAll -> 0
    forward -> C.INDEX_UNSET
    currentIndex > 0 -> currentIndex - 1
    repeatAll -> itemCount - 1
    else -> C.INDEX_UNSET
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
