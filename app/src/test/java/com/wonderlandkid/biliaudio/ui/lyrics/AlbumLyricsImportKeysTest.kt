package com.wonderlandkid.biliaudio.ui.lyrics

import com.wonderlandkid.biliaudio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumLyricsImportKeysTest {

    private fun track(id: Long, uid: String = "", albumId: Long = 7L, index: Int = 0): Track = Track(
        id = id,
        uid = uid,
        albumId = albumId,
        index = index,
        title = "曲目$id",
        startMs = index * 60_000L,
        endMs = (index + 1) * 60_000L,
    )

    @Test
    fun emptyUidTracks_getDistinctOwnKeys() {
        val tracks = albumLyricsImportTracks(
            tracks = listOf(track(1, index = 0), track(2, index = 1)),
            albumTitle = "专辑",
            albumId = 7L,
        )

        assertEquals(listOf("track:1", "track:2"), tracks.map { it.uid })
    }

    @Test
    fun noTracks_fallsBackToAlbumKey() {
        val tracks = albumLyricsImportTracks(tracks = emptyList(), albumTitle = "整张专辑", albumId = 9L)

        assertEquals(listOf("album:9"), tracks.map { it.uid })
        assertEquals("整张专辑", tracks.single().title)
    }

    @Test
    fun nonEmptyUid_keepsStableUid() {
        val tracks = albumLyricsImportTracks(
            tracks = listOf(track(1, uid = "stable-uid")),
            albumTitle = "专辑",
            albumId = 7L,
        )

        assertEquals(listOf("stable-uid"), tracks.map { it.uid })
    }
}
