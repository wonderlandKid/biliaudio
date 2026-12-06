package com.wonderlandkid.biliaudio.ui.library

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistRandomQueueTest {
    private fun song(id: Long, albumId: Long, uid: String, title: String = "Same Title"): TrackWithAlbum {
        val album = Album(
            id = albumId,
            bvid = "BV$albumId",
            cid = albumId,
            title = "Album $albumId",
            artist = "Artist",
            coverUrl = "https://example.test/$albumId.jpg",
            durationMs = 10_000,
        )
        return TrackWithAlbum(
            track = Track(
                id = id,
                uid = uid,
                albumId = albumId,
                index = id.toInt(),
                title = title,
                startMs = 0,
                endMs = 10_000,
            ),
            album = album,
        )
    }

    @Test
    fun `deduplicates by stable uid but keeps same title from different albums`() {
        val queue = randomArtistQueue(
            listOf(
                song(id = 1, albumId = 1, uid = "u1"),
                song(id = 2, albumId = 2, uid = "u2"),
                song(id = 3, albumId = 1, uid = "u1"),
            ),
            random = Random(0),
        )
        assertEquals(2, queue.size)
        assertEquals(setOf(1L, 2L), queue.map { it.track.id }.toSet())
    }

    @Test
    fun `shuffling keeps every distinct song exactly once`() {
        val songs = (1L..20L).map { id -> song(id = id, albumId = id % 3, uid = "u$id") }
        val queue = randomArtistQueue(songs, random = Random(7))
        assertEquals(20, queue.size)
        assertEquals((1L..20L).toSet(), queue.map { it.track.id }.toSet())
        assertEquals(20, queue.map { it.track.id }.distinct().size)
    }

    @Test
    fun `empty song list stays empty`() {
        assertTrue(randomArtistQueue(emptyList()).isEmpty())
    }
}
