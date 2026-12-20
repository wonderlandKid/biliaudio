package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class LyricsSessionLifecycleTest : LyricsSessionFixture() {

    @Test
    fun failedReadDoesNotStartOnlineSearchOrReplaceLocalLyrics() = runTest {
        val h = harness(playbackState(track(1)))
        h.repository.failRead = true
        val handle = h.session.acquire()
        pump()
        assertEquals(0, h.repository.searchCalls)
        assertEquals(0, h.repository.saveCalls)
        assertEquals("歌词加载失败，请重试", h.session.uiState.value.errorMessage)
        handle.close()
    }

    @Test
    fun withoutConsumer_trackChangeDoesNotLoadOrSearch() = runTest {
        val h = harness(playbackState(track(1)))

        pump()

        assertEquals(0, h.repository.getStoredCalls)
        assertEquals(0, h.repository.searchCalls)
        assertNull(h.session.uiState.value.parsed)
    }

    @Test
    fun acquire_loadsStoredLyricsAndExposesSharedState() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]第一行\n[00:02.00]第二行")

        val handle = h.session.acquire()
        pump()

        val state = h.session.uiState.value
        assertEquals(t.lyricsOwnKey(), state.trackUid)
        assertEquals(t.id, state.trackId)
        assertEquals(2, state.parsed?.lines?.size)
        assertEquals(1, h.repository.getStoredCalls)
        handle.close()
    }

    @Test
    fun release_keepsStateReadableAndStopsTracking() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        h.repository.stored[a.lyricsOwnKey()] = stored("[00:01.00]A")
        val handle = h.session.acquire()
        pump()
        val loaded = h.session.uiState.value.parsed

        handle.close()
        h.controller.update(playbackState(b))
        pump()

        assertSame(loaded, h.session.uiState.value.parsed)
        assertEquals(a.id, h.session.uiState.value.trackId)
        assertEquals(1, h.repository.getStoredCalls)
    }

    @Test
    fun reacquireSameTrack_doesNotReadOrParseAgain() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]A")
        val firstHandle = h.session.acquire()
        pump()
        val first = h.session.uiState.value.parsed
        firstHandle.close()

        val second = h.session.acquire()
        pump()

        assertEquals(1, h.repository.getStoredCalls)
        assertSame(first, h.session.uiState.value.parsed)
        second.close()
    }

    @Test
    fun reacquireNewTrack_loadsThatTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        h.repository.stored[a.lyricsOwnKey()] = stored("[00:01.00]A")
        h.repository.stored[b.lyricsOwnKey()] = stored("[00:01.00]B")
        val firstHandle = h.session.acquire()
        pump()
        firstHandle.close()

        h.controller.update(playbackState(b))
        val handle = h.session.acquire()
        pump()

        assertEquals(b.id, h.session.uiState.value.trackId)
        assertEquals(2, h.repository.getStoredCalls)
        handle.close()
    }

    @Test
    fun restoreAfterLastConsumer_marksReloadWithoutLoading() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]A").copy(suppressed = true)
        val handle = h.session.acquire()
        pump()
        assertTrue(h.session.uiState.value.suppressed)

        h.repository.restoreGate = CompletableDeferred()
        h.session.restoreAuto()
        handle.close()
        pump()
        val readsBeforeRestore = h.repository.getStoredCalls

        h.repository.restoreGate?.complete(Unit)
        pump()

        assertEquals(readsBeforeRestore, h.repository.getStoredCalls)
        assertTrue(h.session.uiState.value.suppressed)

        val second = h.session.acquire()
        pump()
        assertEquals(readsBeforeRestore + 1, h.repository.getStoredCalls)
        assertFalse(h.session.uiState.value.suppressed)
        second.close()
    }

    @Test
    fun secondActiveConsumer_keepsLoadingUntilLastHandleCloses() = runTest {
        val a = track(1)
        val b = track(2)
        val c = track(3)
        val h = harness(playbackState(a))
        h.repository.stored[a.lyricsOwnKey()] = stored("[00:01.00]A")
        h.repository.stored[b.lyricsOwnKey()] = stored("[00:01.00]B")
        val first = h.session.acquire()
        pump()
        val second = h.session.acquire()

        first.close()
        h.controller.update(playbackState(b))
        pump()
        assertEquals(b.id, h.session.uiState.value.trackId)

        second.close()
        h.controller.update(playbackState(c))
        pump()
        assertEquals(b.id, h.session.uiState.value.trackId)
        assertEquals(2, h.repository.getStoredCalls)
    }

    @Test
    fun progressTicks_doNotReloadOrReparse() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]A")
        val handle = h.session.acquire()
        pump()
        val firstParsed = h.session.uiState.value.parsed

        repeat(5) { index ->
            h.controller.update(playbackState(t, positionMs = 1_000L * index))
            pump()
        }

        assertEquals(1, h.repository.getStoredCalls)
        assertSame(firstParsed, h.session.uiState.value.parsed)
        assertEquals(4_000L, h.session.playback.value.positionMs)
        handle.close()
    }
}
