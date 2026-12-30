package com.wonderlandkid.biliaudio.player.loudness

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class LoudnessPolicyTest {
    private val album = Album(1, bvid = "A", cid = 1, title = "A", artist = "", coverUrl = "", durationMs = 3000)
    private val order = mapOf(1L to listOf("a", "b", "c"), 2L to listOf("d", "e"))
    private val tracks = order.flatMap { (id, uids) ->
        uids.mapIndexed { index, uid ->
            uid.single() to Song(album.copy(id = id), Track(uid = uid, albumId = id, index = index,
                title = uid, startMs = 0, endMs = 1000))
        }
    }.toMap()

    private fun plan(sequence: String, key: String = "custom:x", settings: Options = Options(),
                     overrides: Map<String, Mode> = emptyMap()) =
        settings.sections(sequence.map(tracks::getValue), key, order, overrides::get).map { it.mode to it.songs.size }

    @get:Rule val temp = TemporaryFolder()

    @Test fun groupRechecksUpgradedAudioAndRetriesMissingMeasurements() {
        val (a, b) = listOf(tracks.getValue('a'), tracks.getValue('b'))
        val store = LoudnessStore(temp.newFolder())
        val group = GroupLoudness(listOf(a, b), store)
        fun save(song: Song, quality: String, energy: Float) = Slices(song.duration).apply {
            power.fill(energy)
            peak = 0.9f
            store.save(song.key(quality), this, store.generation)
        }
        val aac = save(a, "30280", 0.1f)
        save(b, "30280", 0.1f)
        val old = group.resolve(a, a.key("30280"), aac, 0) { it.key("30280") }
        assertEquals(measure(listOf(aac, aac)), old)
        // 多 P 中仅第二首升级，第一首的 key 不变也要作废旧整体增益。
        fun reopen() = group.resolve(a, a.key("30280"), aac, 1) { it.key("30251") }
        assertEquals(null, reopen())
        val flac = save(b, "30251", 0.01f)
        assertEquals(measure(listOf(aac, flac)), reopen())
        assertEquals(null, group.resolve(a, a.key("30251"), null, 1) { it.key("30251") })
        val upgraded = save(a, "30251", 0.03f)
        assertEquals(measure(listOf(upgraded, flac)),
            group.resolve(a, a.key("30251"), upgraded, 1) { it.key("30251") })
    }

    @Test fun playbackStatsDoNotRestartAnalysisButAudioChangesDo() {
        val track = tracks.getValue('a').track
        fun library(a: Album, t: Track = track) = analysisSongs(listOf(a), listOf(TrackWithAlbum(t, a)))
        val original = library(album)
        assertEquals(original, library(album.copy(lastPlayedAt = 1234, playCount = 8)))
        assertNotEquals(original, library(album.copy(cid = 99)))
        assertNotEquals(original, library(album, track.copy(endMs = 900)))
        assertEquals("album:1", analysisSongs(listOf(album), emptyList()).single().track.uid)
    }

    @Test fun onlyContiguousOriginalSequencesShareGainRegardlessOfEntryPoint() {
        for (key in listOf("album:1", "playlist:7", "custom:x", "discography:x", "library")) {
            assertEquals(listOf(Mode.GROUP to 3, Mode.TRACK to 2, Mode.GROUP to 2), plan("abcbdde", key))
            for (partial in listOf("ab", "bc", "ac", "acb", "cba", "abbc", "adbc")) {
                assertEquals(listOf(Mode.TRACK to partial.length), plan(partial, key))
            }
        }
        assertEquals(listOf(Mode.TRACK to 1, Mode.GROUP to 3, Mode.GROUP to 3), plan("aabcabc"))
        val whole = Song(album, album.wholeAlbumTrack())
        assertEquals(Mode.GROUP, Options().sections(listOf(whole), "custom:x", emptyMap()) { null }.single().mode)
    }

    @Test fun forcedPoliciesTakePriorityOverSmartDetection() {
        val key = "playlist:7"
        val overrides = mapOf(key to Mode.TRACK, "album:1" to Mode.OFF)
        assertEquals(listOf(Mode.TRACK to 4), plan("abcd", key, overrides = overrides))
        assertEquals(listOf(Mode.OFF to 3, Mode.TRACK to 1), plan("abcd", overrides = overrides))
        assertEquals(listOf(Mode.GROUP to 4), plan("abcd", key, Options(playlist = Mode.GROUP)))
        assertEquals(listOf(Mode.OFF to 4), plan("abcd", key, Options(enabled = false), overrides))
        assertEquals(listOf(Mode.TRACK to 3, Mode.OFF to 1), plan("abcd", settings = Options(album = Mode.TRACK, singles = Mode.OFF)))
        assertEquals(listOf(Mode.TRACK to 5), plan("abcde", settings = Options(other = Mode.TRACK)))
    }
}
