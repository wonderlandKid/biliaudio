package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.data.db.TrackEntity
import com.wonderlandkid.biliaudio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackIdentityTest {
    @Test
    fun explicitUidWinsAndTailDoesNotGuessEnd() {
        val old = listOf(oldTrack(1, "a", 0, 60_000), oldTrack(2, "b", 60_000, 120_000))
        val moved = match(old, listOf(
            newTrack(1, 0, 60_000, uid = "a"),
            newTrack(2, 60_000, 70_000),
            newTrack(3, 70_000, 120_000, uid = "b"),
        ))
        assertEquals(listOf("a", null, "b"), moved.map { it?.uid })
        assertEquals(listOf(1L, null, 2L), moved.map { it?.id })
        assertEquals(listOf("a", null), match(old, listOf(
            newTrack(1, 0, 80_000), newTrack(2, 80_000, 120_000),
        )).map { it?.uid })
        assertEquals(listOf<TrackEntity?>(null), match(old, listOf(newTrack(1, 0, 60_000, uid = "foreign"))))
    }

    @Test
    fun blankSingleRequiresSameAlbumCidAndStart() {
        val old = listOf(oldTrack(1, "a", 0, 60_000), oldTrack(2, "b", 60_000, 120_000))
        assertEquals(listOf("b"), match(old, listOf(newTrack(1, 60_000, 130_000))).map { it?.uid })
        assertEquals(
            listOf<TrackEntity?>(null, null),
            match(old, listOf(newTrack(1, 0, 60_000), newTrack(2, 60_000, 120_000)), newCid = 999),
        )
        val multi = listOf(oldTrack(1, "p", 0, 100_000, cid = 111))
        assertEquals(listOf<TrackEntity?>(null), match(multi, listOf(newTrack(1, 0, 100_000))))
    }

    @Test
    fun multiPageUsesUniqueSourceCidOnly() {
        val old = listOf(
            oldTrack(1, "p1", 0, 100_000, cid = 111),
            oldTrack(2, "p2", 100_000, 200_000, cid = 222),
        )
        val reordered = match(old, listOf(
            newTrack(1, 0, 100_000, cid = 222),
            newTrack(2, 100_000, 200_000, cid = 111),
        ))
        assertEquals(listOf("p2", "p1"), reordered.map { it?.uid })
        assertEquals(listOf(2L, 1L), reordered.map { it?.id })
        assertEquals(listOf<TrackEntity?>(null), match(old, listOf(newTrack(1, 0, 100_000, cid = 999))))
        val dupOld = listOf(
            oldTrack(1, "p1", 0, 100_000, cid = 111),
            oldTrack(2, "p2", 100_000, 200_000, cid = 111),
        )
        assertEquals(listOf<TrackEntity?>(null), match(dupOld, listOf(newTrack(1, 0, 100_000, cid = 111))))
        assertTrue(match(old, listOf(
            newTrack(1, 0, 100_000, cid = 222), newTrack(2, 100_000, 200_000, cid = 222),
        )).all { it == null })
    }

    @Test
    fun archiveKeepsLocalSourceIdentityThenFallsBackToExternalUid() {
        val localSingle = listOf(oldTrack(1, "local", 0, 60_000))
        assertEquals(
            listOf("local"),
            match(localSingle, listOf(newTrack(1, 0, 60_000, uid = "external")), preferExplicit = false)
                .map { it?.uid },
        )
        val external = newTrack(1, 60_000, 120_000, uid = "external")
        val unmatched = match(localSingle, listOf(external), preferExplicit = false)
        assertEquals(listOf<TrackEntity?>(null), unmatched)
        val kept = external.forRewrite(1L, 0, unmatched.single())
        assertEquals("external", kept.uid)
        assertEquals(0L, kept.id)
        val localMulti = listOf(oldTrack(1, "local-p", 0, 100_000, cid = 111))
        val multiIncoming = newTrack(1, 0, 100_000, uid = "external-p", cid = 111)
        assertEquals(listOf("local-p"), match(localMulti, listOf(multiIncoming), preferExplicit = false).map { it?.uid })
        val dupMulti = listOf(
            newTrack(1, 0, 100_000, uid = "e1", cid = 111),
            newTrack(2, 100_000, 200_000, uid = "e2", cid = 111),
        )
        assertTrue(match(localMulti, dupMulti, preferExplicit = false).all { it == null })
    }

    private fun match(
        old: List<TrackEntity>, incoming: List<Track>,
        oldCid: Long = 111L, newCid: Long = oldCid, preferExplicit: Boolean = true,
    ) = matchPreviousTracks(1L, oldCid, newCid, old, incoming, preferExplicit)

    private fun oldTrack(id: Long, uid: String, startMs: Long, endMs: Long, cid: Long = 0L) = TrackEntity(
        id = id, uid = uid, albumId = 1L, index = 0, title = uid, startMs = startMs, endMs = endMs,
        sourceCid = cid, sourcePage = if (cid > 0L) 1 else 0, sourceOffsetMs = if (cid > 0L) 0L else null,
    )

    private fun newTrack(index: Int, startMs: Long, endMs: Long, uid: String = "", cid: Long = 0L) = Track(
        uid = uid, albumId = 0L, index = index, title = "曲目 $index", startMs = startMs, endMs = endMs,
        sourceCid = cid, sourcePage = if (cid > 0L) 1 else 0, sourceOffsetMs = if (cid > 0L) 0L else null,
    )
}
