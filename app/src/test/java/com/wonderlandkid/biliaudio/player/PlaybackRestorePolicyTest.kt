package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Track
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** 锁住冷启动恢复的曲目匹配优先级与尾音恢复边界。 */
class PlaybackRestorePolicyTest {

    @Test
    fun resolveIndexPrefersTrackIdThenStartThenIndex() {
        val entries = listOf(
            entry(id = 10L, index = 0, startMs = 0L),
            entry(id = 11L, index = 1, startMs = 60_000L),
            entry(id = 12L, index = 2, startMs = 120_000L),
        )

        assertEquals(
            1,
            PlaybackRestore.resolveIndex(entries, session(trackId = 11L, startMs = 0L, index = 0)),
        )
        assertEquals(
            2,
            PlaybackRestore.resolveIndex(entries, session(trackId = 99L, startMs = 120_000L, index = 0)),
        )
        assertEquals(
            1,
            PlaybackRestore.resolveIndex(entries, session(trackId = 99L, startMs = 999L, index = 1)),
        )
        assertEquals(
            0,
            PlaybackRestore.resolveIndex(entries, session(trackId = 99L, startMs = 999L, index = 9)),
        )
    }

    @Test
    fun resolvePositionKeepsTailAndClampsWithinDuration() {
        val entry = entry(id = 10L, index = 0, startMs = 0L, endMs = 10_000L)

        assertEquals(9_499L, PlaybackRestore.resolvePositionMs(entry, session(positionMs = 9_499L)))
        assertEquals(9_500L, PlaybackRestore.resolvePositionMs(entry, session(positionMs = 9_500L)))
        assertEquals(9_999L, PlaybackRestore.resolvePositionMs(entry, session(positionMs = 12_000L)))
        assertEquals(0L, PlaybackRestore.resolvePositionMs(entry, session(positionMs = -5L)))
        val empty = entry(id = 10L, index = 0, startMs = 1_000L, endMs = 1_000L)
        assertEquals(0L, PlaybackRestore.resolvePositionMs(empty, session(positionMs = 1_000L)))
    }

    @Test
    fun restoredTrackAndAbsolutePositionUseTheSameQueueEntry() {
        val entries = listOf(entry(10, 0, 0), entry(11, 1, 60_000))
        val queue = PlaybackQueue(entries, emptyMap(), "album:1")
        val state = queue.initialState(1, 750, RepeatMode.ALL, shuffle = true, discontinuityCount = 3)
        assertEquals(3L, state.positionDiscontinuitySeq)
        assertEquals(entries[1].track, state.currentTrack)
        assertEquals(60_750L, state.albumPositionMs)
        assertEquals(750L, state.positionMs)
        assertEquals(PlaybackMode.SHUFFLE, state.playbackMode)
        assertEquals(false, state.playWhenReady)
    }

    @Test
    fun listObserversIgnoreProgressButReceivePauseAndTrackChanges() = runBlocking {
        val queue = listOf(entry(10, 0, 0), entry(11, 1, 60_000))
        val first = PlaybackState(queue = queue, currentIndex = 0, isPlaying = true)
        val paused = first.copy(isPlaying = false)
        val second = paused.copy(currentIndex = 1)
        val states = flowOf(first, first.copy(positionMs = 250), paused, second, PlaybackState())
        assertEquals(
            listOf(
                PlaybackHighlight(10, 1, true), PlaybackHighlight(10, 1, false),
                PlaybackHighlight(11, 1, false), PlaybackHighlight(null, null, false),
            ),
            states.highlights().toList(),
        )
    }

    @Test
    fun pausedModeChangesSurviveSessionSaveWithoutChangingPosition() {
        val queue = PlaybackQueue(listOf(entry(10, 0, 0)), emptyMap(), "album:1")
        var state = queue.initialState(0, 750, RepeatMode.ALL, shuffle = true)
        for (expected in listOf(PlaybackMode.SEQUENTIAL, PlaybackMode.LOOP_ALL, PlaybackMode.LOOP_ONE, PlaybackMode.SHUFFLE)) {
            val saved = checkNotNull(state.nextPlaybackMode().sessionAt(100))
            state = queue.initialState(0, saved.positionMs, saved.repeatMode, saved.shuffle)
            assertEquals(expected, state.playbackMode)
            assertEquals(750L, state.positionMs)
            assertEquals(false, state.playWhenReady)
        }
        assertEquals(null, state.copy(previewOwner = "draft").sessionAt(101))
    }

    @Test
    fun sessionReuseKeepsVisualOrderAndEvictsLeastRecentlyActivated() {
        val history = QueueHistory()
        fun bookmark(n: Long) = Bookmark("album:$n", "test", entry(10, 0, 0),
            QueueCursor(session(10, positionMs = n)), n, n, emptyList())
        for (n in 1L..10L) history.put(bookmark(n))
        history.put(bookmark(1).copy(recent = 11))
        val preview = history.preview(bookmark(12))
        assertEquals(10, preview.size)
        assertEquals("album:12", preview.last().key)
        assertEquals("album:1", history.latest?.key)
        assertEquals("album:2", history["album:2"]?.key)
        assertEquals(null, history["album:12"])
        assertEquals("album:2", history.put(bookmark(12)))
        assertEquals("album:1", history.items.first().key)
        assertEquals(10, history.items.size)
        history.remove("album:12")
        assertEquals("album:1", history.latest?.key)
    }

    @Test
    fun playlistResumesByUidAcrossAlbumsAndDoesNotInheritRemovedSongsPosition() {
        val a = entry(10, 0, 0)
        val b = entry(20, 0, 0).copy(albumId = 2)
        val queue = PlaybackQueue(listOf(a, b), emptyMap(), "playlist:4")
        val cursor = QueueCursor(session(20, positionMs = 24000).copy(albumId = 2), "u20")
        assertEquals(QueueTarget(1, 24000), queue.locate(cursor))
        assertEquals(QueueTarget(0, 0), queue.locate(cursor.copy(completed = true)))
        assertEquals(QueueTarget(0, 0), queue.copy(entries = listOf(a)).locate(cursor))
    }

    @Test
    fun changedAlbumSplitKeepsAbsoluteTimeAndCursorRoundTrips() {
        val queue = PlaybackQueue(listOf(entry(12, 0, 0), entry(13, 1, 60000)), emptyMap(), "album:1")
        val saved = QueueCursor(session(10, 50000, 1, 25000).copy(shuffle = true), "u10", seed = 42)
        val json = kotlinx.serialization.json.Json
        val decoded = json.decodeFromString(QueueCursor.serializer(), json.encodeToString(QueueCursor.serializer(), saved))
        assertEquals(saved, decoded)
        assertEquals(QueueTarget(1, 15000), queue.locate(decoded))
    }

    @Test
    fun earlierNextBoundaryMovesTailToNextSegmentEvenWithSameUid() {
        val queue = PlaybackQueue(listOf(entry(10, 0, 0, 210000), entry(11, 1, 210000)), emptyMap(), "album:1")
        val cursor = QueueCursor(session(10, positionMs = 230000), "u10")
        assertEquals(QueueTarget(1, 20000), queue.locate(cursor))
        assertEquals(QueueTarget(1, 0), queue.locate(cursor.copy(session = session(10, positionMs = 210000))))
    }

    @Test
    fun independentSourcesIgnoreChangesToEarlierSongLengths() {
        val b = entry(11, 1, 90000)
        val cursor = QueueCursor(session(11, 60000, 1, 15000), "u11")
        for (song in listOf(b.copy(isLocalAlbum = true), b.copy(track = b.track.copy(sourceCid = 12)))) {
            val queue = PlaybackQueue(listOf(entry(10, 0, 0, 90000), song), emptyMap(), "album:1")
            assertEquals(QueueTarget(1, 15000), queue.locate(cursor))
            assertEquals(QueueTarget(0, 0), queue.locate(cursor.copy(uid = "deleted")))
        }
    }

    @Test
    fun directPlayClampsIndexesButNeverSubstitutesADeletedTrack() {
        val queue = PlaybackQueue(listOf(entry(10, 0, 0), entry(11, 1, 60000)), emptyMap(), "album:1")
        fun start(request: QueueRequest) = request.plan(queue, play = true).target
        assertEquals(QueueTarget(1, 0), start(QueueRequest.Album(1, index = 9)))
        assertEquals(QueueTarget(0, 0), start(QueueRequest.Album(1, trackId = 10)))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { start(QueueRequest.Album(1, trackId = 12)) }
    }

    @Test
    fun resumeDistinguishesBrowsingCompletedAndExplicitSelection() {
        val first = entry(10, 0, 0)
        val queue = PlaybackQueue(listOf(entry(11, 1, 60000), first), emptyMap(), "playlist:1")
        val cursor = QueueCursor(session(10, positionMs = 700), "u10")
        val saved = Bookmark(queue.contextKey, "list", first, cursor, 1, 1, emptyList())
        val resume = QueueRequest.Resume(saved)
        assertEquals(QueueTarget(1, 700), resume.plan(queue, true).target)
        val done = QueueRequest.Resume(saved.copy(cursor = cursor.copy(completed = true)))
        assertEquals(QueuePlan(queue, QueueTarget(0, 0), restoring = true), done.plan(queue, false))
        assertEquals(QueuePlan(queue, QueueTarget(0, 0)), done.plan(queue, true))
        assertEquals(QueuePlan(queue, QueueTarget(1, 0)), QueueRequest.Resume(saved, "u10").plan(queue, true))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            QueueRequest.Resume(saved, "gone").plan(queue, true)
        }
    }

    @Test
    fun loadingUsesNewIntentEvenWhenOldMediaSendsAPlaybackCallback() {
        val old = PlaybackState(queueKey = "album:2", playWhenReady = false)
        val pending = PendingSwitch("playlist:1", true)
        assertEquals("playlist:1", pending.project(old).preparingKey)
        assertEquals(true, pending.project(old).showPause)
        pending.play = false
        val paused = pending.project(old.copy(playWhenReady = true))
        assertEquals(null, paused.preparingKey)
        assertEquals(false, paused.showPause)
        assertEquals("album:2", paused.queueKey)
    }

    private fun entry(
        id: Long,
        index: Int,
        startMs: Long,
        endMs: Long = startMs + 60_000L,
    ): QueueEntry {
        val track = Track(
            id = id,
            uid = "u$id",
            albumId = 1L,
            index = index,
            title = "曲$id",
            startMs = startMs,
            endMs = endMs,
        )
        return QueueEntry(
            track = track,
            albumId = 1L,
            albumTitle = "专辑",
            artist = "歌手",
            coverUrl = "",
            albumDurationMs = 180_000L,
        )
    }

    private fun session(
        trackId: Long = 0L,
        startMs: Long = 0L,
        index: Int = 0,
        positionMs: Long = 0L,
    ) = PlaybackSession(
        albumId = 1L,
        trackId = trackId,
        trackStartMs = startMs,
        trackIndex = index,
        positionMs = positionMs,
    )
}
