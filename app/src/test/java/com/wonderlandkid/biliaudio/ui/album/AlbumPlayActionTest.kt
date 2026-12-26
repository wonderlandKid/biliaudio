package com.wonderlandkid.biliaudio.ui.album

import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.album.AlbumPlayAction.*
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumPlayActionTest {
    private val key = "album:42"
    private val playing = PlaybackState(queueKey = key, isPlaying = true, playWhenReady = true)
    private val buffering = playing.copy(isPlaying = false, isLoading = true)

    @Test
    fun replayAndBufferingKeepActionWhileTrackIndicatorFollowsAudio() {
        val states = listOf(playing, playing.copy(preparingKey = key), buffering, playing)
        val snapshots = states.map { it.albumSnapshot(key, resumable = true) }
        assertEquals(listOf(Replay), snapshots.map { it.action }.distinct())
        assertEquals(listOf(false, true, true, false), snapshots.map { it.preparing })
        assertEquals(listOf(true, true, false, true), snapshots.map { it.isPlaying })
    }

    @Test
    fun newAlbumChangesOnceEvenWhenBookmarkArrivesDuringBuffering() {
        val track = Track(albumId = 42, index = 0, title = "A", startMs = 0, endMs = 1000)
        val entry = QueueEntry(track, 42, "Album", "Artist", "", albumDurationMs = 1000)
        val other = playing.copy(queueKey = "playlist:1", queue = listOf(entry), currentIndex = 0)
        val loading = other.copy(preparingKey = key, isLoading = true)
        val actions = listOf(other, loading, buffering, buffering, playing).mapIndexed { index, state ->
            state.albumSnapshot(key, resumable = index >= 3).action
        }
        assertEquals(listOf(PlayAll, Replay, Replay, Replay, Replay), actions)
        assertEquals(Resume, other.albumSnapshot(key, resumable = true).action)
        assertEquals(PlayAll, other.copy(error = "failed").albumSnapshot(key, false).action)
    }

    @Test
    fun pauseFailureAndCompletionReleaseButton() {
        for (state in listOf(buffering.copy(playWhenReady = false), buffering.copy(error = "failed"))) {
            val paused = state.albumSnapshot(key, resumable = true)
            assertEquals(Resume, paused.action)
            assertEquals(false, paused.preparing)
        }
        val ended = playing.copy(isPlaying = false)
        assertEquals(PlayAll, ended.albumSnapshot(key, resumable = false).action)
    }
}
