package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsTrackerTest {

    @Test
    fun recordPlayed_dedupesByTrackIdHonorsPreviewAndQueueSeed() = runTest {
        var previewing = false
        val events = mutableListOf<String>()
        val tracker = PlaybackStatsTracker(
            scope = backgroundScope,
            isPreviewing = { previewing },
            onTrackPlayed = { albumId, trackId -> events += "played:$albumId:$trackId" },
            onTrackStarted = { albumId, trackUid -> events += "started:$albumId:$trackUid" },
            onListeningTime = { _, _, _ -> },
            elapsedRealtime = { 0L },
        )

        tracker.recordPlayed(null)
        runCurrent()
        assertTrue(events.isEmpty())

        tracker.resetRecordedTrack(10L)
        tracker.recordPlayed(entry(10, "u10"))
        runCurrent()
        assertTrue(events.isEmpty())

        tracker.recordPlayed(entry(11, ""))
        tracker.recordPlayed(entry(11, ""))
        tracker.recordPlayed(entry(12, "u12"))
        runCurrent()
        assertEquals(
            listOf(
                "played:1:11",
                "started:1:album:1",
                "played:1:12",
                "started:1:u12",
            ),
            events,
        )

        events.clear()
        previewing = true
        tracker.recordPlayed(entry(13, "u13"))
        runCurrent()
        assertTrue(events.isEmpty())

        previewing = false
        tracker.resetRecordedTrack(13L)
        tracker.recordPlayed(entry(13, "u13"))
        runCurrent()
        assertTrue(events.isEmpty())

        tracker.resetRecordedTrack(null)
        tracker.recordPlayed(entry(13, "u13"))
        runCurrent()
        assertEquals(listOf("played:1:13", "started:1:u13"), events)
    }

    @Test
    fun listeningTicks_clampDeltaAndFlushAtFiveSeconds() = runTest {
        var now = 1_000L
        val added = mutableListOf<Triple<Long, String, Long>>()
        val tracker = PlaybackStatsTracker(
            scope = backgroundScope,
            isPreviewing = { false },
            onTrackPlayed = { _, _ -> },
            onTrackStarted = { _, _ -> },
            onListeningTime = { albumId, trackUid, deltaMs ->
                added += Triple(albumId, trackUid, deltaMs)
            },
            elapsedRealtime = { now },
        )
        val song = entry(1, "u1", albumId = 3L)

        tracker.accumulateListeningStats { song }
        now = 2_500L
        tracker.accumulateListeningStats { song }
        now = 3_000L
        tracker.accumulateListeningStats { song }
        now = 4_000L
        tracker.accumulateListeningStats { song }
        now = 5_000L
        tracker.accumulateListeningStats { song }
        now = 6_000L
        tracker.accumulateListeningStats { song }
        runCurrent()
        assertTrue(added.isEmpty())

        now = 7_000L
        tracker.accumulateListeningStats { song }
        runCurrent()
        assertEquals(listOf(Triple(3L, "u1", 5_500L)), added)

        now = 8_250L
        tracker.accumulateListeningStats { song }
        tracker.flushListeningStats()
        runCurrent()
        assertEquals(Triple(3L, "u1", 1_000L), added.last())
    }

    @Test
    fun trackSwitch_flushesOldTrackThenAttributesTickDeltaToNewTrack() = runTest {
        var now = 1_000L
        val added = mutableListOf<Triple<Long, String, Long>>()
        val tracker = PlaybackStatsTracker(
            scope = backgroundScope,
            isPreviewing = { false },
            onTrackPlayed = { _, _ -> },
            onTrackStarted = { _, _ -> },
            onListeningTime = { albumId, trackUid, deltaMs ->
                added += Triple(albumId, trackUid, deltaMs)
            },
            elapsedRealtime = { now },
        )
        val first = entry(1, "u1", albumId = 1L)
        val second = entry(2, "", albumId = 1L)

        tracker.accumulateListeningStats { first }
        now = 1_500L
        tracker.accumulateListeningStats { first }
        now = 1_700L
        tracker.accumulateListeningStats { second }
        runCurrent()
        assertEquals(listOf(Triple(1L, "u1", 500L)), added)

        now = 1_900L
        tracker.accumulateListeningStats { second }
        tracker.flushListeningStats()
        runCurrent()
        assertEquals(
            listOf(
                Triple(1L, "u1", 500L),
                Triple(1L, "album:1", 400L),
            ),
            added,
        )
    }

    @Test
    fun previewShortCircuitsListeningAndTransitionsResetAnchor() = runTest {
        var now = 1_000L
        var previewing = true
        val added = mutableListOf<Triple<Long, String, Long>>()
        val tracker = PlaybackStatsTracker(
            scope = backgroundScope,
            isPreviewing = { previewing },
            onTrackPlayed = { _, _ -> },
            onTrackStarted = { _, _ -> },
            onListeningTime = { albumId, trackUid, deltaMs ->
                added += Triple(albumId, trackUid, deltaMs)
            },
            elapsedRealtime = { now },
        )
        val song = entry(1, "u1", albumId = 2L)

        tracker.accumulateListeningStats { song }
        runCurrent()
        assertTrue(added.isEmpty())

        previewing = false
        tracker.accumulateListeningStats { song }
        now = 1_250L
        tracker.accumulateListeningStats { song }
        tracker.flushListeningStats()
        runCurrent()
        assertEquals(listOf(Triple(2L, "u1", 250L)), added)

        now = 1_500L
        tracker.accumulateListeningStats { song }
        tracker.resetListeningStats()
        runCurrent()
        assertEquals(Triple(2L, "u1", 250L), added.last())

        now = 2_000L
        tracker.accumulateListeningStats { song }
        tracker.flushListeningStats()
        runCurrent()
        assertEquals(2, added.size)

        now = 2_250L
        tracker.accumulateListeningStats { song }
        tracker.resetListeningStats()
        runCurrent()
        assertEquals(3, added.size)
        assertEquals(Triple(2L, "u1", 250L), added.last())

        now = 2_500L
        tracker.accumulateListeningStats { song }
        tracker.flushListeningStats()
        runCurrent()
        assertEquals(3, added.size)
    }

    private fun entry(id: Long, uid: String, albumId: Long = 1L): QueueEntry {
        val track = Track(
            id = id,
            uid = uid,
            albumId = albumId,
            index = 0,
            title = "曲$id",
            startMs = 0L,
            endMs = 180_000L,
        )
        return QueueEntry(
            track = track,
            albumId = albumId,
            albumTitle = "专辑",
            artist = "歌手",
            coverUrl = "",
            albumDurationMs = 180_000L,
        )
    }
}
