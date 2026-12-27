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
    fun `moveInGroup only reorders inside the same group`() {
        val entries = listOf(
            entry(1),
            entry(2, "g1"),
            entry(3, "g1"),
            entry(4, "g1"),
            entry(5, "g2"),
        )
        assertEquals(listOf("item-1", "item-2", "item-3", "item-4", "item-5"), entries.ids())
        val moved = moveInGroup(entries, itemId = "item-4", toOffset = 0)
        assertEquals(listOf("item-1", "item-4", "item-2", "item-3", "item-5"), moved.ids())
        assertEquals(listOf(null, "g1", "g1", "g1", "g2"), moved.map { it.groupId })

        val movedDown = moveInGroup(entries, itemId = "item-2", toOffset = 2)
        assertEquals(listOf("item-1", "item-3", "item-4", "item-2", "item-5"), movedDown.ids())

        assertSame(entries, moveInGroup(entries, itemId = "item-1", toOffset = 0))
        assertSame(entries, moveInGroup(entries, itemId = "item-2", toOffset = 0))
        assertSame(entries, moveInGroup(entries, itemId = "missing", toOffset = 0))
    }

    @Test
    fun `detachTrack becomes standalone at a top level position`() {
        val entries = listOf(
            entry(1, "g1"),
            entry(2, "g1"),
            entry(3, "g1"),
            entry(4, "g2"),
            entry(5, "g2"),
        )
        val beforeGroup = detachTrack(entries, "item-2", toBlock = 0)
        assertEquals(listOf("item-2", "item-1", "item-3", "item-4", "item-5"), beforeGroup.ids())
        assertEquals(listOf(null, "g1", "g1", "g2", "g2"), beforeGroup.map { it.groupId })

        val afterGroup = detachTrack(entries, "item-2", toBlock = 1)
        assertEquals(listOf("item-1", "item-3", "item-2", "item-4", "item-5"), afterGroup.ids())
        assertEquals(listOf("g1", "g1", null, "g2", "g2"), afterGroup.map { it.groupId })

        val atEnd = detachTrack(entries, "item-5", toBlock = 2)
        assertEquals(listOf("item-1", "item-2", "item-3", "item-4", "item-5"), atEnd.ids())
        assertEquals(listOf("g1", "g1", "g1", "g2", null), atEnd.map { it.groupId })

        val onlyItem = detachTrack(listOf(entry(1, "g1"), entry(2, "g2")), "item-1", toBlock = 0)
        assertEquals(listOf("item-1", "item-2"), onlyItem.ids())
        assertEquals(listOf(null, "g2"), onlyItem.map { it.groupId })

        val standalone = listOf(entry(1), entry(2))
        assertSame(standalone, detachTrack(standalone, "item-1", toBlock = 1))
    }

    @Test
    fun `editing one visible segment keeps the other side of an insertion intact`() {
        val entries = listOf(entry(1, "g"), entry(2), entry(4, "g"), entry(3, "g"))
        val last = entries.toBlocks().last()
        assertSame(entries, entries.replaceBlock(last, last.entries))
        assertEquals(entries.take(2), entries.replaceBlock(last, emptyList()))
        val dissolved = entries.replaceBlock(last, last.entries.map { it.copy(groupId = null) })
        assertEquals(listOf("g", null, null, null), dissolved.map { it.groupId })
        assertEquals(entries.ids(), dissolved.ids())
        assertEquals(entries.take(1) + entries.drop(2), deleteEntry(entries, "item-2"))
    }
}
