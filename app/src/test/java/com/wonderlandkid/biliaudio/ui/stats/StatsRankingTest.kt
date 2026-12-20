package com.wonderlandkid.biliaudio.ui.stats

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackPlayStat
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsRankingTest {
    @Test
    fun wholeAlbumUsesPlaybackIdentityAndOrphanedRowsAreSkipped() {
        val album = Album(id = 7, bvid = "BV", cid = 9, title = "A", artist = "B", coverUrl = "", durationMs = 3000)
        val stats = listOf("deleted", "album:8", "album:7").map { TrackPlayStat(it, 7, 5, 1000) }
        val row = rankedTracks(stats, emptyList(), mapOf(7L to album)).single()
        assertEquals(-7L, row.song.track.id)
        assertEquals("album:7", row.song.track.uid)
        assertEquals(5, row.playCount)
    }
}
