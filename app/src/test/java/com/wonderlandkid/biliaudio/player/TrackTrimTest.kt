package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTrimTest {
    @Test
    fun libraryKeysIncludeUnsplitAlbumsAndUseRealTrackKeysForSplitAlbums() {
        val split = Album(1, bvid = "BV1", cid = 1, title = "专辑", artist = "", coverUrl = "", durationMs = 1000)
        val unsplit = split.copy(id = 2, bvid = "BV2")
        val song = Track(uid = "song", albumId = split.id, index = 0, title = "歌曲", startMs = 0, endMs = 1000)
        assertEquals(
            setOf("song", "album:2"),
            TrackTrim.libraryKeys(listOf(split, unsplit), listOf(TrackWithAlbum(song, split))),
        )
    }

    @Test
    fun labelReportsGainRelativeToTheMiddleLevel() {
        for (level in -TrackTrim.MaxLevel..TrackTrim.MaxLevel) {
            val relativeDb = 20 * log10(TrackTrim.gain(level).toDouble() / TrackTrim.gain(0))
            val label = TrackTrim.gainLabel(level).substringBefore(" dB").toDouble()
            assertEquals(relativeDb, label, 0.0001)
        }
        assertEquals("0 dB（基准）", TrackTrim.gainLabel(0))
        assertEquals("+1 dB", TrackTrim.gainLabel(1))
        assertEquals("-1 dB", TrackTrim.gainLabel(-1))
    }

    @Test
    fun albumKeysUseTrackUidsAndFallBackForUnsplitAlbums() {
        val track = Track(uid = "song-a", albumId = 1, index = 0, title = "歌曲", startMs = 0, endMs = 1000)
        val blankUid = track.copy(index = 1, uid = "")

        assertEquals(setOf("album:9"), TrackTrim.albumKeys(9, emptyList()))
        assertEquals(setOf("song-a", "album:1"), TrackTrim.albumKeys(1, listOf(track, blankUid)))
    }

    @Test
    fun albumBatchKeysIncludeStaleCurrentPlaybackKey() {
        val albumKeys = setOf("track-a", "track-b")

        assertEquals(
            setOf("track-a", "track-b", "album:7"),
            TrackTrim.keysForAlbumBatch(albumKeys, "album:7"),
        )
        assertEquals(albumKeys, TrackTrim.keysForAlbumBatch(albumKeys, "track-a"))
        assertEquals(albumKeys, TrackTrim.keysForAlbumBatch(albumKeys, null))
    }
}
