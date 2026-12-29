package com.wonderlandkid.biliaudio.ui.player

import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class EditableTracksTest {
    private fun entry(id: Int, index: Int = id): QueueEntry = QueueEntry(
        track = Track(
            id = id.toLong(),
            uid = "uid-$id",
            albumId = 1L,
            index = index,
            title = "Song $id",
            startMs = 0L,
            endMs = 60_000L,
        ),
        albumId = 1L,
        albumTitle = "Album",
        artist = "Artist",
        coverUrl = "",
        albumDurationMs = 600_000L,
        itemId = "item-$id",
    )

    private fun List<QueueEntry>.ids() = map { it.itemId }

    @Test
    fun movingOneTrackPreservesItsNeighborsAndDuplicateIdentities() {
        val entries = listOf(entry(1), entry(2), entry(3), entry(1).copy(itemId = "duplicate"))
        assertEquals(listOf("item-1", "item-3", "duplicate", "item-2"), moveTrack(entries, 1, 3).ids())
        assertEquals(listOf("duplicate", "item-1", "item-2", "item-3"), moveTrack(entries, 3, 0).ids())
        assertSame(entries, moveTrack(entries, 2, 2))
        assertSame(entries, moveTrack(entries, 4, 0))
    }

    @Test
    fun `multi selection toggles by song identity`() {
        val selection = com.wonderlandkid.biliaudio.ui.components.SongSelection()
        val album = com.wonderlandkid.biliaudio.data.model.Album(bvid = "BV1", cid = 1, title = "A",
            artist = "B", coverUrl = "", durationMs = 1000)
        fun song(i: Int) = com.wonderlandkid.biliaudio.data.model.TrackWithAlbum(entry(i).track, album)
        selection.toggle(song(1))
        selection.toggle(song(2))
        selection.toggle(song(1))
        assertEquals(false, selection.checked("uid-1"))
        assertEquals(true, selection.checked("uid-2"))
        selection.clear()
        assertEquals(false, selection.active)
    }
}
