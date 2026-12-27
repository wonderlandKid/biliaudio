package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import org.junit.Assert.*
import org.junit.Test

class AlbumDiscoveryTest {
    private val now = 100 * DAY_MS
    private fun album(id: Long, artist: String = "A") =
        Album(id = id, bvid = "BV$id", cid = id, artist = artist, title = "T$id", coverUrl = "", durationMs = 60000)
    private val current = album(1)
    private val recent = album(2).copy(lastPlayedAt = now - DAY_MS)
    private val older = album(3, "a").copy(lastPlayedAt = now - 32 * DAY_MS)
    private val other = album(4, "B")
    private val pool = AlbumPool(listOf(current, recent, older, other), mapOf(3L to 5000L), now)

    @Test fun dailyPicksPreferOlderFavouritesAndDifferentArtists() {
        val picks = pool.daily(emptySet())
        assertEquals(older, picks.first().album)
        assertTrue("32" in picks.first().reason)
        assertEquals(other, picks[1].album)
        assertEquals(setOf(1L, 3L, 4L), picks.map { it.album.id }.toSet())
        assertEquals(recent, pool.daily(setOf(1L, 3L, 4L)).first().album)
        assertEquals(1, AlbumPool(listOf(current), emptyMap(), now).daily(emptySet()).size)
        assertTrue(AlbumPool(emptyList(), emptyMap(), now).daily(emptySet()).isEmpty())
    }

    @Test fun relayHonoursArtistRecentExclusionsAndChange() {
        val artist = RelaySettings(RelayMode.ARTIST)
        assertEquals(older, pool.next(current, artist, emptySet(), null))
        assertNull(pool.next(current, artist, setOf(3), null))
        assertEquals(recent, pool.next(current, artist.copy(avoidRecent = false), setOf(3), null))
        assertEquals(other, pool.next(current, RelaySettings(RelayMode.SMART), emptySet(), 3))
        assertNull(pool.next(current, RelaySettings(RelayMode.RANDOM), setOf(3, 4), null))
    }

    @Test fun onlyAlbumQueuesOutsideRepeatAndPreviewCanRelay() {
        val entry = PlaybackMapping.buildQueueEntries(current, listOf(current.wholeAlbumTrack())).single()
        val state = PlaybackState(queue = listOf(entry), currentIndex = 0, queueKey = "album:1")
        assertEquals(1L, state.relayOrigin())
        assertEquals(1L, state.copy(shuffle = true).relayOrigin())
        assertNull(state.copy(previewOwner = "draft").relayOrigin())
        for (mode in listOf(RepeatMode.ONE, RepeatMode.ALL)) assertNull(state.copy(repeatMode = mode).relayOrigin())
        for (key in listOf("playlist:1", "artist:A", "library", "album:2")) assertNull(state.copy(queueKey = key).relayOrigin())
        val saved = QueueSummary("album:1", "A", entry, 500, active = false, completed = false)
        assertEquals(setOf(1L), listOf(saved).unfinishedAlbums())
        assertTrue(listOf(saved.copy(completed = true), saved.copy(active = true)).unfinishedAlbums().isEmpty())
    }
}
