package com.wonderlandkid.biliaudio.ui.playlist

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.data.model.PlaylistWithTracks
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistSelectionTest {
    private fun song(uid: String) = TrackWithAlbum(
        track = Track(uid = uid, albumId = 1L, index = 0, title = uid, startMs = 0L, endMs = 1_000L),
        album = Album(bvid = "BV1", cid = 1L, title = "专辑", artist = "歌手", coverUrl = "", durationMs = 1_000L),
    )

    @Test
    fun `confirmation uses full candidates in order and keeps hidden selections`() {
        val candidates = listOf(song("a"), song("b"), song("c"))
        val selected = linkedSetOf("c", "a")
        val visibleAfterSearch = candidates.filter { it.track.uid == "b" }
        assertTrue(visibleAfterSearch.none { it.track.uid in selected })
        assertEquals(
            listOf("a", "c"),
            selectedSongsInOrder(candidates, selected).map { it.track.uid },
        )
        assertTrue(selectedSongsInOrder(candidates, emptySet()).isEmpty())
    }

    @Test
    fun `playlist entries mirror persisted order and groups`() {
        val playlist = PlaylistWithTracks(
            playlist = Playlist(id = 1L, name = "歌单"),
            tracks = listOf(song("a"), song("b"), song("c")),
            groupIds = listOf("g1", "g1", null),
        )
        val entries = playlistQueueEntries(playlist)
        assertEquals(listOf("a", "b", "c"), entries.map { it.track.uid })
        assertEquals(listOf("g1", "g1", null), entries.map { it.groupId })
        assertEquals(
            listOf<String?>(null, null, null),
            playlistQueueEntries(playlist.copy(groupIds = emptyList())).map { it.groupId },
        )
    }
}
