package com.wonderlandkid.biliaudio.ui.player

import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class EditableTracksTest {
    private fun entry(id: Int, groupId: String? = null, index: Int = id): QueueEntry = QueueEntry(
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
        groupId = groupId,
    )

    private fun List<QueueEntry>.ids() = map { it.itemId }

    @Test
    fun `blocks group consecutive group ids and keep blank as standalone`() {
        val entries = listOf(
            entry(1, "g1"),
            entry(2, "g1"),
            entry(3),
            entry(4, "g2"),
            entry(5, "g2"),
            entry(6, "g2"),
            entry(7, ""),
        )
        val split = listOf(entry(1, "g"), entry(2), entry(3, "g")).toBlocks()
        assertEquals(3, split.distinctBy { it.key }.size)
        val blocks = entries.toBlocks()
        assertEquals(listOf(2, 1, 3, 1), blocks.map { it.entries.size })
        assertEquals(listOf("g1", null, "g2", null), blocks.map { it.groupId })
        assertEquals(listOf(0, 2, 3, 6), blocks.map { it.start })
        assertEquals(listOf("item-1", "item-2", "item-3", "item-4", "item-5", "item-6", "item-7"), blocks.flatMap { it.entries }.ids())
    }

    @Test
    fun `moveBlock reorders whole groups and standalone tracks without mixing`() {
        val entries = listOf(
            entry(1),
            entry(2, "g1"),
            entry(3, "g1"),
            entry(4),
            entry(5, "g2"),
        )
        val movedGroup = moveBlock(entries, from = 1, to = 3)
        assertEquals(listOf("item-1", "item-4", "item-5", "item-2", "item-3"), movedGroup.ids())
        assertEquals(listOf(null, null, "g2", "g1", "g1"), movedGroup.map { it.groupId })

        val movedStandalone = moveBlock(entries, from = 2, to = 0)
        assertEquals(listOf("item-4", "item-1", "item-2", "item-3", "item-5"), movedStandalone.ids())
        assertEquals(listOf(null, null, "g1", "g1", "g2"), movedStandalone.map { it.groupId })

        assertSame(entries, moveBlock(entries, from = 1, to = 1))
        assertSame(entries, moveBlock(entries, from = 99, to = 0))
    }

    @Test
    fun `removing a block never removes a duplicate from a different block`() {
        val entries = listOf(entry(1, "g"), entry(2, "g"), entry(1).copy(itemId = "other"))
        val blocks = entries.toBlocks()
        assertEquals(entries.takeLast(1), removeBlock(entries, blocks.first()))
        assertEquals(entries.take(2), removeBlock(entries, blocks.last()))
    }

    @Test
    fun `insertion splits an album until removed`() {
        val entries = listOf(entry(1, "g"), entry(2), entry(3, "g"))
        val blocks = entries.toBlocks()
        val restored = removeBlock(entries, blocks[1])
        assertEquals(listOf("item-1", "item-3"), restored.toBlocks().single().entries.ids())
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
