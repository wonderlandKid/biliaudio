package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class LyricsSessionPlaybackTest : LyricsSessionFixture() {

    @Test
    fun lyricsStateMatchesPlayback_onlyForSameTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val uiState = LyricsUiState(trackId = a.id, parsed = null)

        assertTrue(
            uiState.matchesPlayback(LyricsPlaybackState(trackId = a.id, positionMs = 9_000, isPlaying = true)),
        )
        assertFalse(
            uiState.matchesPlayback(LyricsPlaybackState(trackId = b.id, positionMs = 9_000, isPlaying = true)),
        )
    }

    @Test
    fun singleAndMultiPageTracks_locateSameLineForSameTrackPosition() = runTest {
        val single = Track(
            id = 11,
            uid = "",
            albumId = 7L,
            index = 0,
            title = "同名单曲",
            startMs = 0L,
            endMs = 60_000L,
            sourceCid = 0L,
            sourcePage = 0,
        )
        val multi = Track(
            id = 12,
            uid = "",
            albumId = 7L,
            index = 1,
            title = "同名单曲",
            startMs = 60_000L,
            endMs = 120_000L,
            sourceCid = 999L,
            sourcePage = 2,
        )
        val timeline = LyricsTimeline.of(listOf(lyricLine(0), lyricLine(10_000), lyricLine(20_000)))

        listOf(single, multi).forEach { track ->
            val state = playbackState(track, positionMs = 15_000)
            val key = state.toLyricsTrackKey()
            val effectiveTime = LyricsTimeline.effectiveTimeMs(state.positionMs, 500, key.durationMs)
            assertEquals(60_000L, key.durationMs)
            assertEquals(1, timeline.indexAt(effectiveTime))
        }
        assertFalse(single.lyricsOwnKey() == multi.lyricsOwnKey())
    }

    @Test
    fun staleLineTapAfterSwitch_doesNotSeekNewTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        h.repository.stored[a.lyricsOwnKey()] = stored("[00:10.00]A")
        val handle = h.session.acquire()
        pump()

        // 模拟旧行在 A 渲染时绑定的回调，切到 B 后再执行。
        val staleSeek = boundLineSeek(h.session, a.id)
        h.controller.update(playbackState(b))
        pump()
        staleSeek(10_000)

        assertNull(h.controller.seekToTrackMs)
        handle.close()
    }

    @Test
    fun oldTrackLateMatch_doesNotOverwriteNewTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        // A 没有快照，自动匹配卡在 gate；B 有快照，立即加载。
        h.repository.stored[b.lyricsOwnKey()] = stored("[00:01.00]B")
        h.repository.searchGate = CompletableDeferred()
        h.repository.nonCancellableSearch = true
        h.repository.onlineResults = listOf(
            OnlineLyricCandidate(
                id = 1,
                name = "A 在线",
                artist = "歌手",
                durationSec = 180,
                rawLyrics = "[00:01.00]迟到 A",
            ),
        )
        val handle = h.session.acquire()
        pump()
        assertTrue(h.session.uiState.value.isSearching)

        h.controller.update(playbackState(b))
        pump()
        assertEquals(b.id, h.session.uiState.value.trackId)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)

        h.repository.searchGate?.complete(Unit)
        pump()

        assertEquals(b.id, h.session.uiState.value.trackId)
        assertEquals(b.title, h.session.uiState.value.title)
        val line = h.session.uiState.value.parsed?.lines?.single() as LyricItem.NormalLyric
        assertEquals("B", line.content)
        handle.close()
    }

    @Test
    fun offset_updatesStatePersistsAndSeekUsesIt() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:10.00]行")
        val handle = h.session.acquire()
        pump()

        h.session.adjustOffset(500)
        pump()

        assertEquals(500L, h.session.uiState.value.delayMs)
        assertEquals(t.lyricsOwnKey() to 500L, h.repository.delayUpdates.last())

        h.session.seekToLine(t.id, 10_000)
        assertEquals(9_500L, h.controller.seekToTrackMs)
        handle.close()
    }
}
