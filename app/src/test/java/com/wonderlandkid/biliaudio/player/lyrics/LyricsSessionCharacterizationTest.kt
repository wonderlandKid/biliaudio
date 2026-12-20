package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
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
internal class LyricsSessionCharacterizationTest : LyricsSessionFixture() {

    @Test
    fun actionsWithoutLoadedTrack_areNoOps() = runTest {
        val h = harness(playbackState(track(1)))

        h.session.adjustOffset(500)
        h.session.resetOffset()
        h.session.suppress()
        h.session.useLocal()
        h.session.useOnline()
        h.session.searchOnline()
        assertNull(h.session.beginLocalImport())
        pump()

        assertEquals(0, h.repository.getStoredCalls)
        assertEquals(0, h.repository.searchCalls)
        assertEquals(0, h.repository.saveCalls)
        assertTrue(h.repository.delayUpdates.isEmpty())
        assertTrue(h.preferences.online.isEmpty())
        assertEquals(0L, h.session.uiState.value.delayMs)
    }

    @Test
    fun previewPlayback_hasNoImportTargetAndIgnoresTrackActions() = runTest {
        val h = harness(playbackState(track(1)).copy(previewOwner = "draft"))
        val handle = h.session.acquire()
        pump()

        assertNull(h.session.beginLocalImport())
        h.session.searchOnline()
        h.session.adjustOffset(500)
        h.session.suppress()
        h.session.useLocal()
        h.session.useOnline()
        pump()

        assertEquals(0, h.repository.getStoredCalls)
        assertEquals(0, h.repository.searchCalls)
        assertTrue(h.repository.delayUpdates.isEmpty())
        assertFalse(h.session.uiState.value.isLoading)
        handle.close()
    }

    @Test
    fun offset_updatesActiveLegacyStoredRowAndClamps() = runTest {
        val t = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(t))
        h.repository.stored["album:7"] = StoredLyrics(
            trackUid = "album:7",
            rawLyrics = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
            sourceName = "旧本地.lrc",
            isManual = true,
        )
        val handle = h.session.acquire()
        pump()

        h.session.adjustOffset(31_000)
        pump()
        assertEquals(30_000L, h.session.uiState.value.delayMs)
        assertEquals("album:7" to 30_000L, h.repository.delayUpdates.last())

        h.session.adjustOffset(1_000)
        pump()
        assertEquals(1, h.repository.delayUpdates.size)

        h.session.resetOffset()
        pump()
        assertEquals(0L, h.session.uiState.value.delayMs)
        assertEquals("album:7" to 0L, h.repository.delayUpdates.last())

        h.session.resetOffset()
        pump()
        assertEquals(2, h.repository.delayUpdates.size)
        handle.close()
    }

    @Test
    fun manualSelection_copiesSharedLegacyLocalLyricsWithOffset() = runTest {
        val t = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(t))
        h.repository.stored["album:7"] = StoredLyrics(
            trackUid = "album:7",
            rawLyrics = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
            sourceName = "旧本地.lrc",
            delayMs = 1_200L,
            isManual = true,
        )
        val handle = h.session.acquire()
        pump()

        val candidate = OnlineLyricCandidate(
            id = 9,
            name = "在线版",
            artist = "歌手",
            durationSec = 180,
            rawLyrics = "[00:01.00]在线",
        )
        h.session.selectCandidate(candidate)
        pump()

        val own = h.repository.stored.getValue(t.lyricsOwnKey())
        assertEquals(LyricSourceType.LOCAL_FILE, own.sourceType)
        assertEquals("[00:01.00]旧本地", own.rawLyrics)
        assertEquals("旧本地.lrc", own.sourceName)
        assertEquals(1_200L, own.delayMs)
        assertTrue(own.isManual)
        val state = h.session.uiState.value
        assertEquals("在线", (state.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        assertEquals(9L, state.selectedCandidateId)
        assertEquals("旧本地.lrc", state.localSourceName)
        assertTrue(state.prefersOnline)
        assertEquals(1_200L, state.delayMs)
        val legacy = h.repository.stored.getValue("album:7")
        assertEquals("[00:01.00]旧本地", legacy.rawLyrics)
        assertFalse(legacy.suppressed)
        handle.close()
    }

    @Test
    fun manualSelection_ignoresLateAutoMatchFromOldGeneration() = runTest {
        val t = track(1, title = "同名单曲")
        val h = harness(playbackState(t))
        h.repository.searchGate = CompletableDeferred()
        h.repository.nonCancellableSearch = true
        h.repository.onlineResults = listOf(albumCandidate("[00:01.00]自动"))
        val handle = h.session.acquire()
        pump()
        assertTrue(h.session.uiState.value.isSearching)

        val manual = OnlineLyricCandidate(
            id = 9,
            name = "手动",
            artist = "歌手",
            durationSec = 180,
            rawLyrics = "[00:01.00]手动",
        )
        h.session.selectCandidate(manual)
        pump()
        assertEquals(9L, h.session.uiState.value.selectedCandidateId)
        assertEquals(
            "手动",
            (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content,
        )

        h.repository.searchGate?.complete(Unit)
        pump()
        assertEquals(9L, h.session.uiState.value.selectedCandidateId)
        val state = h.session.uiState.value
        assertEquals(
            "手动",
            (state.parsed!!.lines.single() as LyricItem.NormalLyric).content,
        )
        assertEquals("[00:01.00]手动", h.repository.stored[t.lyricsOwnKey()]?.rawLyrics)
        handle.close()
    }

    @Test
    fun manualCandidateWithUnparseableLyrics_keepsExistingLyricsAndShowsMessage() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]已有")
        val handle = h.session.acquire()
        pump()
        val before = h.session.uiState.value.parsed

        h.session.selectCandidate(
            OnlineLyricCandidate(
                id = 5,
                name = "空",
                artist = "歌手",
                durationSec = 180,
                rawLyrics = "   ",
            ),
        )
        pump()

        assertEquals("歌词为空或无法解析", h.session.uiState.value.message)
        assertSame(before, h.session.uiState.value.parsed)
        assertEquals(0, h.repository.saveCalls)
        handle.close()
    }

    @Test
    fun manualSearch_updatesCandidatesWithoutReloadingCurrentLyrics() = runTest {
        val t = track(1, title = "同名单曲")
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]已有")
        val handle = h.session.acquire()
        pump()
        val before = h.session.uiState.value.parsed
        h.repository.onlineResults = listOf(albumCandidate("[00:01.00]候选"))

        h.session.searchOnline()
        pump()

        val state = h.session.uiState.value
        assertSame(before, state.parsed)
        assertFalse(state.isLoading)
        assertFalse(state.isSearching)
        assertEquals(listOf(1L), state.candidates.map { it.id })
        assertEquals(1L, state.recommendedCandidateId)
        handle.close()
    }
}
