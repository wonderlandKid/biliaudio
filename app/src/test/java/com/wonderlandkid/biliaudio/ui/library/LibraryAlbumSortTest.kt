package com.wonderlandkid.biliaudio.ui.library

import com.materialkolor.hct.Hct
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.theme.NEUTRAL_COVER_SEED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LibraryAlbumSortTest {
    private fun album(
        id: Long,
        title: String = "Album $id",
        artist: String = "Artist",
        createdAt: Long = id,
        lastPlayedAt: Long? = null,
    ) = Album(
        id = id,
        bvid = "BV$id",
        cid = id,
        title = title,
        artist = artist,
        coverUrl = "https://example.test/$id.jpg",
        durationMs = 10_000,
        createdAt = createdAt,
        updatedAt = createdAt,
        lastPlayedAt = lastPlayedAt,
    )

    @Test
    fun `title and artist sorts use names then title`() {
        val albums = listOf(
            album(1, title = "Beta", artist = "Zed"),
            album(2, title = "Alpha", artist = "Amy"),
            album(3, title = "Gamma", artist = "Amy"),
        )

        assertEquals(listOf(2L, 1L, 3L), sortAlbums(albums, LibraryAlbumSort.TITLE).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), sortAlbums(albums, LibraryAlbumSort.ARTIST).map { it.id })
    }

    @Test
    fun `recently played puts unplayed albums last`() {
        val albums = listOf(
            album(1, lastPlayedAt = null),
            album(2, lastPlayedAt = 300),
            album(3, lastPlayedAt = 100),
        )

        assertEquals(
            listOf(2L, 3L, 1L),
            sortAlbums(albums, LibraryAlbumSort.RECENT_PLAYED).map { it.id },
        )
    }

    @Test
    fun `recently added puts newest first`() {
        val albums = listOf(
            album(1, createdAt = 100),
            album(2, createdAt = 300),
            album(3, createdAt = 200),
        )

        assertEquals(
            listOf(2L, 3L, 1L),
            sortAlbums(albums, LibraryAlbumSort.RECENT_ADDED).map { it.id },
        )
    }

    @Test
    fun `shuffle is deterministic per seed and keeps all albums`() {
        val albums = (1L..12L).map { id -> album(id) }
        val first = sortAlbums(albums, LibraryAlbumSort.SHUFFLE, randomSeed = 7L)
        val second = sortAlbums(albums, LibraryAlbumSort.SHUFFLE, randomSeed = 7L)
        val other = sortAlbums(albums, LibraryAlbumSort.SHUFFLE, randomSeed = 8L)

        assertEquals(first.map { it.id }, second.map { it.id })
        assertEquals(albums.map { it.id }.toSet(), first.map { it.id }.toSet())
        assertNotEquals(first.map { it.id }, other.map { it.id })
    }

    @Test
    fun `color sort keeps missing and neutral covers at the end`() {
        val albums = listOf(
            album(1, title = "Missing"),
            album(2, title = "Neutral"),
            album(3, title = "Blue"),
            album(4, title = "Green"),
            album(5, title = "Red"),
            album(6, title = "Also Missing"),
        )
        val colors = mapOf(
            2L to NEUTRAL_COVER_SEED,
            3L to Hct.from(270.0, 60.0, 50.0).toInt(),
            4L to Hct.from(150.0, 60.0, 50.0).toInt(),
            5L to Hct.from(30.0, 60.0, 50.0).toInt(),
        )

        assertEquals(
            listOf(5L, 4L, 3L, 2L, 6L, 1L),
            sortAlbums(albums, LibraryAlbumSort.COLOR, colors = colors).map { it.id },
        )
    }

    @Test
    fun `empty library stays empty for every sort`() {
        LibraryAlbumSort.entries.forEach { sort ->
            assertEquals(emptyList<Album>(), sortAlbums(emptyList(), sort))
        }
    }
}
