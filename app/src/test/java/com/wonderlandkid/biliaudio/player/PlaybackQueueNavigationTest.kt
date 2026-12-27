package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlaybackQueueNavigationTest {
    @Test
    fun nextAdvancesAndWrapsOnlyOnRepeatAll() {
        assertEquals(SkipTarget.Item(1), next(0))
        assertEquals(SkipTarget.Item(2), next(1))
        assertEquals(SkipTarget.Restart, next(2))
        assertEquals(SkipTarget.Item(0), next(2, repeatAll = true))
    }

    @Test
    fun previousRewindsAndWrapsOnlyOnRepeatAll() {
        assertEquals(SkipTarget.Item(1), previous(2))
        assertEquals(SkipTarget.Item(0), previous(1))
        assertEquals(SkipTarget.Restart, previous(0))
        assertEquals(SkipTarget.Item(2), previous(0, repeatAll = true))
    }

    @Test
    fun previousRestartsOnlyAfterFourSecondsEvenInShuffle() {
        assertEquals(SkipTarget.Item(0), previous(1, positionMs = 4_000))
        assertEquals(SkipTarget.Shuffled, previous(1, positionMs = 4_000, shuffle = true))
        assertEquals(SkipTarget.Restart, previous(1, positionMs = 4_001, shuffle = true))
        assertEquals(SkipTarget.Restart, previous(1, positionMs = 4_001))
        assertEquals(SkipTarget.Shuffled, next(1, shuffle = true))
    }

    @Test
    fun emptyOrInvalidCursorIsIgnoredAndSingleTrackCanLoop() {
        assertEquals(SkipTarget.Ignore, next(0, count = 0))
        assertEquals(SkipTarget.Ignore, previous(-1))
        assertEquals(SkipTarget.Ignore, next(3))
        assertEquals(SkipTarget.Restart, next(0, count = 1))
        assertEquals(SkipTarget.Item(0), next(0, count = 1, repeatAll = true))
    }

    @Test
    fun renamingAnAlbumPreservesPlaylistOrderAndOnlyRenamesVirtualTrack() {
        val album = Album(id = 1, bvid = "BV1", cid = 2, title = "原名", artist = "甲",
            coverUrl = "", durationMs = 60_000)
        val other = album.copy(id = 2)
        val entries = listOf(entry(album, -1), entry(other, -2), entry(album, 3))
        val queue = PlaybackQueue(entries, mapOf(1L to album, 2L to other), "playlist:9", preShuffled = true)
        val edited = queue.renameAlbum(1, "新名", "乙")
        assertEquals(listOf("新名", "曲-2", "曲3"), edited.entries.map { it.track.title })
        assertEquals(listOf("乙", "甲", "乙"), edited.entries.map { it.artist })
        assertEquals("新名", edited.albums.getValue(1).title)
        assertEquals("原名", queue.albums.getValue(1).title)
        assertEquals("playlist:9", edited.contextKey)
        assertEquals(true, edited.preShuffled)
        assertSame(edited, edited.renameAlbum(1, "新名", "乙"))
        assertSame(queue, queue.renameAlbum(99, "新名", "乙"))
    }

    @Test
    fun albumBlocksRequireCompleteUninterruptedOriginalOrder() {
        val a = Album(id = 1, bvid = "BV1", cid = 2, title = "A", artist = "甲", coverUrl = "", durationMs = 60_000)
        val b = a.copy(id = 2)
        val tracks = listOf(entry(a, 1), entry(a, 2), entry(b, 3), entry(b, 4), entry(b, 5))
        val library = tracks.map { com.wonderlandkid.biliaudio.data.model.TrackWithAlbum(it.track, if (it.albumId == 1L) a else b) }
        fun group(vararg indices: Int) = markCompleteAlbums(indices.map(tracks::get), library)
        val queue = markCompleteAlbums(tracks, library)
        assertEquals(listOf(2, 3), queue.groupBy { it.groupId }.values.map { it.size })
        for (partial in listOf(group(0), group(1, 0), group(0, 2, 1), group(0, 2, 3, 1, 4))) {
            assertEquals(true, partial.all { it.groupId == null })
        }
        val mixed = PlaybackQueue(queue, mapOf(1L to a, 2L to b), "album:1")
            .added(library.take(1), grouped = false, after = 0)
        assertEquals(true, mixed.entries[1].priority)
        assertEquals(null, mixed.entries[1].groupId)
        assertEquals(6, mixed.entries.distinctBy { it.itemId }.size)
        val cursor = QueueCursor(PlaybackSession(1, 1, 0, 0, 1234), "t1", itemId = mixed.entries[1].itemId)
        assertEquals(QueueTarget(1, 1234), mixed.locate(cursor))
        assertEquals(mixed.order(), decodeOrder(kotlinx.serialization.json.Json.encodeToString(mixed.order())))
        assertEquals(listOf(StoredItem("t1")), decodeOrder("[\"t1\"]"))
        assertEquals(listOf(1L, 2L), mixed.covers().map { it.albumId })
    }

    private fun next(index: Int, count: Int = 3, repeatAll: Boolean = false, shuffle: Boolean = false) =
        skipTarget(index, count, forward = true, positionMs = 5_000, shuffle = shuffle, repeatAll = repeatAll)

    private fun previous(index: Int, positionMs: Long = 0, repeatAll: Boolean = false, shuffle: Boolean = false) =
        skipTarget(index, 3, forward = false, positionMs = positionMs, shuffle = shuffle, repeatAll = repeatAll)

    private fun entry(album: Album, id: Long) = QueueEntry(
        track = Track(id = id, uid = "t$id", albumId = album.id, index = 0,
            title = "曲$id", startMs = 0, endMs = album.durationMs),
        albumId = album.id, albumTitle = album.title, artist = album.artist,
        coverUrl = "", albumDurationMs = album.durationMs,
    )
}
