package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.impl.forRewrite
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.LOCAL_ALBUM_SOURCE
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.player.loudness.Song
import com.wonderlandkid.biliaudio.ui.album.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 播放层纯逻辑单元测试：队列构建、分曲 → MediaItem 规格映射、进度换算。
 *
 * 不依赖 Android 运行时（MediaItem 转换的 Android 部分由 [PlaybackMapping.toMediaItem] 承担，
 * 这里验证其纯数据前驱 [TrackPlaySpec]，可在 JVM 上稳定运行）。
 */
class PlaybackMappingTest {
    @Test fun audioLabelUsesSelectedFormatAndWholeSourceDuration() {
        val entry = PlaybackMapping.buildQueueEntries(album(), listOf(track(1, 0, 0, 60_000))).single()
        val online = PlaybackAudioSource.ONLINE
        assertEquals("AAC · 约 192 kbps · 在线", entry.audioLabel(online, "audio/mp4a-latm", 192000, 1))
        assertEquals("FLAC · 约 800 kbps · 缓存", entry.audioLabel(PlaybackAudioSource.LOCAL, "audio/flac", -1, 18000000))
        assertEquals("MP3 · 约 240 kbps · 本地", entry.copy(isLocalAlbum = true).audioLabel(null, "audio/mpeg", -1, 1800000))
        assertEquals("约 240 kbps · 在线", entry.copy(track = entry.track.copy(sourceCid = 1)).audioLabel(online, null, -1, 1800000))
        assertEquals("在线", entry.audioLabel(online, null, -1, 0))
        assertEquals(null, entry.audioLabel(null, null, -1, 0))
    }


    @Test fun draftEdgesFollowTheNextUnsavedStartAndStopExactlyAtIt() {
        val tracks = listOf(SegmentDraft(1, 0, "A"), SegmentDraft(2, 60_100, "B")).toTracks(album())
        val tail = tracks.first().boundary(PreviewEdge.TAIL, 180_000)
        assertEquals(52_100L, tail.startMs)
        assertEquals(tracks.last().startMs, tail.endMs)
        val head = tracks.last().boundary(PreviewEdge.HEAD, 180_000)
        assertEquals(55_100L, head.startMs)
        assertEquals(65_100L, head.endMs)
        assertEquals(0L, tracks.first().boundary(PreviewEdge.HEAD, 180_000).startMs)
        assertEquals(0L, tracks.first().copy(endMs = 500).boundary(PreviewEdge.TAIL, 180_000).startMs)
    }

    @Test fun reimportReusesLoudnessOnlyForMatchingAudio() {
        val old = track(42, 0, 0, 60_000).copy(uid = "stable")
        val input = old.copy(id = 0, uid = "", title = "新标题")
        val updated = input.forRewrite(1, 0, old)
        val key = Song(album(), old).key("30280")
        assertEquals(key, Song(album(), updated).key("30280"))
        assertFalse(key == Song(album(), updated.copy(endMs = 60_100)).key("30280"))
        assertFalse(key == Song(album(), updated).key("30251"))
        assertFalse(key == Song(album().copy(cid = 999), updated).key("30280"))
        val moved = input.copy(startMs = 100).forRewrite(1, 0, old)
        assertEquals(42L, moved.id)
        assertFalse(key == Song(album(), moved).key("30280"))
        val fresh = input.forRewrite(2, 0, old)
        assertEquals(0L, fresh.id)
        assertTrue(fresh.uid.isNotBlank() && fresh.uid != old.uid)
        assertEquals("external", input.copy(uid = "external").forRewrite(2, 0, null).uid)
    }

    private fun album(
        id: Long = 1L,
        durationMs: Long = 180_000L,
        title: String = "测试专辑",
    ) = Album(
        id = id,
        bvid = "BV1xx411c7mD",
        cid = 123L,
        title = title,
        artist = "测试艺术家",
        coverUrl = "https://i0.hdslb.com/test.jpg",
        durationMs = durationMs,
    )

    private fun track(
        id: Long,
        index: Int,
        startMs: Long,
        endMs: Long,
        albumId: Long = 1L,
        title: String = "曲目$index",
    ) = Track(
        id = id,
        albumId = albumId,
        index = index,
        title = title,
        startMs = startMs,
        endMs = endMs,
    )

    // 队列构建

    @Test
    fun buildQueueEntries_fromAlbum_sortsByTrackIndexAndFillsAlbumInfo() {
        val album = album()
        val tracks = listOf(
            track(id = 2L, index = 1, startMs = 45_000L, endMs = 120_000L),
            track(id = 1L, index = 0, startMs = 0L, endMs = 45_000L),
        )
        val entries = PlaybackMapping.buildQueueEntries(album, tracks)

        assertEquals(2, entries.size)
        // 按 index 排序，而不是按传入顺序
        assertEquals(1L, entries[0].track.id)
        assertEquals(2L, entries[1].track.id)
        assertEquals(album.id, entries[0].albumId)
        assertEquals(album.title, entries[0].albumTitle)
        assertEquals(album.artist, entries[0].artist)
        assertEquals(album.coverUrl, entries[0].coverUrl)
        assertEquals(album.durationMs, entries[0].albumDurationMs)
        assertEquals(45_000L, entries[0].durationMs)
    }

    @Test
    fun buildQueueEntries_fromSongs_preservesOrderAndAlbumInfo() {
        val album1 = album(id = 1L)
        val album2 = album(id = 2L, title = "第二张专辑")
        val songs = listOf(
            TrackWithAlbum(track(id = 10L, index = 0, startMs = 0L, endMs = 60_000L, albumId = 2L), album2),
            TrackWithAlbum(track(id = 20L, index = 0, startMs = 0L, endMs = 90_000L, albumId = 1L), album1),
        )
        val entries = PlaybackMapping.buildQueueEntries(songs)

        assertEquals(2, entries.size)
        assertEquals(10L, entries[0].track.id)
        assertEquals(2L, entries[0].albumId)
        assertEquals("第二张专辑", entries[0].albumTitle)
        assertEquals(20L, entries[1].track.id)
        assertEquals(1L, entries[1].albumId)
    }

    // 分曲 → MediaItem 规格

    @Test
    fun localSongPlaysWholeFileWhileKeepingAlbumPosition() {
        val album = album().copy(source = LOCAL_ALBUM_SOURCE)
        val track = track(id = 2L, index = 1, startMs = 30_000L, endMs = 90_000L)
            .copy(uid = "local-song", sourceOffsetMs = 0L)
        val entries = PlaybackMapping.buildQueueEntries(album, listOf(track))

        val spec = TrackPlaySpec(entries.single(), "content://song")

        assertTrue(entries.single().isLocalAlbum)
        assertFalse(spec.clipEnabled)
        assertEquals(0L, spec.clipStartMs)
        assertEquals(60_000L, spec.clipEndMs - spec.clipStartMs)
        assertEquals(35_000L, PlaybackMapping.trackPositionToAlbumPosition(track, 5_000L))
    }

    @Test
    fun buildPlaySpecs_mapsClipRangeAndMetadata() {
        val album = album()
        val entries = PlaybackMapping.buildQueueEntries(
            album,
            listOf(track(id = 7L, index = 0, startMs = 30_000L, endMs = 95_500L)),
        )
        val specs = entries.map { TrackPlaySpec(it, "https://cdn.example/audio.m4s") }

        assertEquals(1, specs.size)
        val spec = specs[0]
        assertEquals("https://cdn.example/audio.m4s", spec.audioUrl)
        assertEquals("biliaudio:track:7", spec.mediaId)
        assertEquals(30_000L, spec.clipStartMs)
        assertEquals(95_500L, spec.clipEndMs)
        assertEquals(65_500L, spec.clipEndMs - spec.clipStartMs)
        assertEquals("曲目0", spec.entry.track.title)
        assertEquals("测试艺术家", spec.entry.artist)
        assertEquals("测试专辑", spec.entry.albumTitle)
        assertEquals("https://i0.hdslb.com/test.jpg", spec.entry.coverUrl)
    }

    @Test
    fun buildPlaySpecs_sanitizesNegativeStartAndEmptyClip() {
        val album = album()
        val entries = PlaybackMapping.buildQueueEntries(
            album,
            listOf(
                track(id = 1L, index = 0, startMs = -500L, endMs = 10_000L),
                track(id = 2L, index = 1, startMs = 10_000L, endMs = 10_000L),
            ),
        )
        val specs = entries.map { TrackPlaySpec(it, "https://cdn.example/audio.m4s") }

        // 负起点收敛到 0
        assertEquals(0L, specs[0].clipStartMs)
        assertEquals(10_000L, specs[0].clipEndMs)
        // 空区间至少保留 1ms，避免 ClippingMediaSource 创建失败
        assertEquals(10_000L, specs[1].clipStartMs)
        assertEquals(10_001L, specs[1].clipEndMs)
    }

    @Test
    fun buildPlaySpecs_missingAudioUrl_throwsReadableError() {
        val entries = PlaybackMapping.buildQueueEntries(
            album(),
            listOf(track(id = 1L, index = 0, startMs = 0L, endMs = 10_000L)),
        )
        try {
            TrackPlaySpec(entries.single(), "")
            fail("缺少音频流地址时应抛出异常")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message.orEmpty().contains("音频流获取失败"))
        }
    }


    @Test
    fun buildPlaySpecs_multiPageUsesPerTrackSourceAndNoClipping() {
        val album = album(durationMs = 250_000L).copy(pageCount = 2)
        val page1 = track(id = 1L, index = 0, startMs = 0L, endMs = 100_000L)
            .copy(uid = "p1", sourceCid = 111L, sourcePage = 1, sourceOffsetMs = 0L)
        val page2 = track(id = 2L, index = 1, startMs = 100_000L, endMs = 250_000L)
            .copy(uid = "p2", sourceCid = 222L, sourcePage = 2, sourceOffsetMs = 0L)
        val entries = PlaybackMapping.buildQueueEntries(album, listOf(page1, page2))

        val specs = entries.map { TrackPlaySpec(it, "https://cdn.example/${it.track.uid}.m4s") }

        assertEquals("https://cdn.example/p1.m4s", specs[0].audioUrl)
        assertEquals("https://cdn.example/p2.m4s", specs[1].audioUrl)
        // 多 P 曲目是完整分 P 流：播放起点从 0 开始，且不做 Clipping（避免切歌缝隙）
        assertEquals(0L, specs[1].clipStartMs)
        assertEquals(150_000L, specs[1].clipEndMs)
        assertFalse(specs[0].clipEnabled)
        assertFalse(specs[1].clipEnabled)
        // 专辑时间轴仍然是累计的，进度条/歌词页可正常换算
        assertEquals(100_000L, specs[1].clipStartMs + page2.startMs)
    }

    @Test
    fun buildPlaySpecs_keepsSameSizeAsQueue() {
        val album = album()
        val entries = PlaybackMapping.buildQueueEntries(
            album,
            (0..4).map { index ->
                track(id = index.toLong() + 1, index = index, startMs = index * 10_000L, endMs = (index + 1) * 10_000L)
            },
        )
        val specs = entries.map { TrackPlaySpec(it, "https://cdn.example/audio.m4s") }
        assertEquals(entries.size, specs.size)
        specs.forEachIndexed { index, spec ->
            assertEquals(entries[index].track.id, spec.entry.track.id)
            assertEquals(entries[index].track.startMs, spec.clipStartMs)
            assertEquals(entries[index].track.endMs, spec.clipEndMs)
        }
    }

    // 进度换算

    @Test
    fun trackPositionToAlbumPosition_addsTrackStart() {
        val track = track(id = 1L, index = 2, startMs = 90_000L, endMs = 150_000L)
        assertEquals(90_000L, PlaybackMapping.trackPositionToAlbumPosition(track, 0L))
        assertEquals(120_000L, PlaybackMapping.trackPositionToAlbumPosition(track, 30_000L))
        // 超出曲长收敛到曲尾
        assertEquals(150_000L, PlaybackMapping.trackPositionToAlbumPosition(track, 999_999L))
        // 负进度收敛到曲首
        assertEquals(90_000L, PlaybackMapping.trackPositionToAlbumPosition(track, -5_000L))
    }

    @Test
    fun albumPositionToTrackPosition_subtractsTrackStartAndClamps() {
        val track = track(id = 1L, index = 2, startMs = 90_000L, endMs = 150_000L)
        assertEquals(0L, PlaybackMapping.albumPositionToTrackPosition(track, 90_000L))
        assertEquals(30_000L, PlaybackMapping.albumPositionToTrackPosition(track, 120_000L))
        assertEquals(0L, PlaybackMapping.albumPositionToTrackPosition(track, 0L))
        assertEquals(60_000L, PlaybackMapping.albumPositionToTrackPosition(track, 180_000L))
    }

    @Test
    fun findQueueIndexAtAlbumPosition_findsTrackContainingPosition() {
        val album = album()
        val entries = PlaybackMapping.buildQueueEntries(
            album,
            listOf(
                track(id = 1L, index = 0, startMs = 0L, endMs = 60_000L),
                track(id = 2L, index = 1, startMs = 60_000L, endMs = 120_000L),
                track(id = 3L, index = 2, startMs = 120_000L, endMs = 180_000L),
            ),
        )
        assertEquals(QueueTarget(1, 0L), PlaybackMapping.previewStart(entries, album.id, 60_000L))
        assertEquals(QueueTarget(1, 1234L), PlaybackMapping.previewStart(entries, album.id, 61_234L))
        assertEquals(null, PlaybackMapping.previewStart(entries.drop(1), album.id, 500L))
        assertEquals(0, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, album.id, 0L))
        assertEquals(0, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, album.id, 59_999L))
        assertEquals(1, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, album.id, 60_000L))
        assertEquals(2, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, album.id, 179_999L))
        // 越界 / 别的专辑 → -1
        assertEquals(-1, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, album.id, 180_000L))
        assertEquals(-1, PlaybackMapping.findQueueIndexAtAlbumPosition(entries, albumId = 99L, albumPositionMs = 10_000L))
    }

    @Test
    fun clampAlbumPosition_keepsInsideAlbumDuration() {
        assertEquals(0L, PlaybackMapping.clampAlbumPosition(-100L, 180_000L))
        assertEquals(42_000L, PlaybackMapping.clampAlbumPosition(42_000L, 180_000L))
        // 收缩到 duration - 1，保证能落在最后一首区间内
        assertEquals(179_999L, PlaybackMapping.clampAlbumPosition(180_000L, 180_000L))
        assertEquals(0L, PlaybackMapping.clampAlbumPosition(10_000L, 0L))
    }
}
