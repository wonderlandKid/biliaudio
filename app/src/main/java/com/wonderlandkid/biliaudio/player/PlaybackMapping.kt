package com.wonderlandkid.biliaudio.player

import android.net.Uri
import com.wonderlandkid.biliaudio.player.loudness.Ticket
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.isLocal

/** 保留原队列条目，只计算播放源所需的裁剪区间。 */
internal class TrackPlaySpec(val entry: QueueEntry, val audioUrl: String) {
    init {
        require(audioUrl.isNotBlank()) { "音频流获取失败，请重试" }
    }

    val mediaId = PlaybackMapping.MEDIA_ID_PREFIX + entry.track.id +
        if (entry.itemId == entry.track.uid) "" else ":${entry.itemId}"
    val clipEnabled = !entry.isLocalAlbum && !entry.track.hasOwnSource
    private val start = entry.track.playbackStartMs
    val clipStartMs = start.coerceAtLeast(0L)
    // 保留负起点裁掉后的原终点，空区间至少给 Media3 留 1ms。
    val clipEndMs = (start + entry.durationMs).coerceAtLeast(clipStartMs + 1)
}

/**
 * 播放层纯逻辑映射：队列构建、MediaItem 规格、曲内/专辑绝对进度换算。
 *
 * 设计依据 docs/DESIGN.md「播放架构（关键决策）」：
 * - 队列元素 = 一首歌 → MediaItem(audioUrl) + ClippingConfiguration(track.startMs, track.endMs)；
 * - 曲内进度 = player.currentPosition（裁剪后从 0 开始）；
 * - 专辑绝对进度 = track.startMs + 曲内进度。
 */
internal object PlaybackMapping {

    /** MediaItem.mediaId 前缀，便于在日志 / 通知排障时识别。 */
    const val MEDIA_ID_PREFIX = "biliaudio:track:"

    /** 单张专辑 → 队列（按 [Track.index] 排序，保证播放顺序与专辑内顺序一致）。 */
    fun buildQueueEntries(album: Album, tracks: List<Track>): List<QueueEntry> =
        tracks.sortedBy { it.index }.map { track -> entryOf(album, track) }

    /** 歌曲 + 所属专辑列表（音乐库 / 搜索结果）→ 队列（保持传入顺序）。 */
    fun buildQueueEntries(songs: List<TrackWithAlbum>): List<QueueEntry> =
        songs.map { song -> entryOf(song.album, song.track) }

    /** 规格 → Media3 MediaItem（含裁剪配置与通知栏元数据）。 */
    @OptIn(UnstableApi::class)
    fun toMediaItem(spec: TrackPlaySpec, localArtworkPath: String?, ticket: Ticket?): MediaItem {
        val entry = spec.entry
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(entry.track.title)
            .setArtist(entry.artist)
            .setAlbumTitle(entry.albumTitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
        when {
            !localArtworkPath.isNullOrBlank() -> metadataBuilder.setArtworkUri(Uri.fromFile(java.io.File(localArtworkPath)))
            entry.coverUrl.isNotBlank() -> metadataBuilder.setArtworkUri(Uri.parse(entry.coverUrl))
        }
        return MediaItem.Builder()
            .setMediaId(spec.mediaId)
            // 供 ResolvingDataSource 通过 DataSpec.key 识别当前媒体项（FLAC 输入缓冲恢复用）。
            .setCustomCacheKey(spec.mediaId)
            .setUri(spec.audioUrl)
            .setTag(ticket)
            .setMediaMetadata(metadataBuilder.build())
            .apply {
                if (spec.clipEnabled) {
                    setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(spec.clipStartMs)
                            .setEndPositionMs(spec.clipEndMs)
                            // B 站 fMP4 实测可 seek；这里仍允许不可 seek 的流裁剪到非 0 起点，避免直接创建失败
                            .setAllowUnseekableMedia(true)
                            .build(),
                    )
                }
            }
            .build()
    }

    /** 曲内进度 → 专辑音频流的绝对进度。 */
    fun trackPositionToAlbumPosition(track: Track, positionMs: Long): Long =
        (track.startMs + positionMs.coerceAtLeast(0L))
            .coerceAtMost(maxOf(track.startMs, track.endMs))

    /** 专辑绝对进度 → 曲内进度（越界时收敛到 [0, 曲长]）。 */
    fun albumPositionToTrackPosition(track: Track, albumPositionMs: Long): Long =
        (albumPositionMs - track.startMs).coerceIn(0L, track.durationMs)

    /**
     * 在同专辑队列中查找包含 [albumPositionMs] 的曲目下标；找不到返回 -1。
     *
     * 分割点恰好落在边界时归入下一首。
     */
    fun findQueueIndexAtAlbumPosition(
        entries: List<QueueEntry>,
        albumId: Long,
        albumPositionMs: Long,
    ): Int = entries.indexOfFirst { entry ->
        entry.albumId == albumId &&
            albumPositionMs >= entry.track.startMs &&
            albumPositionMs < entry.track.endMs
    }

    internal fun previewStart(entries: List<QueueEntry>, albumId: Long, targetMs: Long): QueueTarget? {
        val index = findQueueIndexAtAlbumPosition(entries, albumId, targetMs)
        val entry = entries.getOrNull(index) ?: return null
        return QueueTarget(index, albumPositionToTrackPosition(entry.track, targetMs))
    }

    /** 把专辑绝对进度收敛到 [0, albumDurationMs - 1]，避免落在最后一首的 endMs 边界之外。 */
    fun clampAlbumPosition(albumPositionMs: Long, albumDurationMs: Long): Long {
        val duration = albumDurationMs.coerceAtLeast(1L)
        return albumPositionMs.coerceIn(0L, duration - 1L)
    }

    private fun entryOf(album: Album, track: Track): QueueEntry = QueueEntry(
        track = track,
        albumId = album.id,
        albumTitle = album.title,
        artist = album.artist,
        coverUrl = album.coverUrl,
        coverLocalPath = album.coverLocalPath,
        albumDurationMs = album.durationMs,
        isLocalAlbum = album.isLocal,
    )
}
