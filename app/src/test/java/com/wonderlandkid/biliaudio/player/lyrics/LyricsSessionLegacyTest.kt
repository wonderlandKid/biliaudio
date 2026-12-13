package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class LyricsSessionLegacyTest : LyricsSessionFixture() {

    @Test
    fun blankUidTracksInSameAlbum_areNotTreatedAsSameTrack() = runTest {
        // 两首同专辑曲目都回退到 album:<id> 存储键；trackId 不同必须触发重新加载。
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "同名单曲", startMs = 180_000L)
        val h = harness(playbackState(a))
        val handle = h.session.acquire()
        pump()
        assertEquals(a.id, h.session.uiState.value.trackId)

        h.controller.update(playbackState(b))
        pump()

        assertEquals(b.id, h.session.uiState.value.trackId)
        // 每首曲目：自己的键 + 历史 album:<id> 回退，各 2 次
        assertEquals(4, h.repository.getStoredCalls)
        handle.close()
    }

    @Test
    fun blankUid_autoMatchIsAttributedToOwnTrack() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "同名单曲", startMs = 180_000L)
        val h = harness(playbackState(a))
        h.repository.onlineResults = listOf(albumCandidate(), albumCandidate().copy(id = -2, durationSec = 29))
        val handle = h.session.acquire()
        pump()
        assertEquals(a.id, h.session.uiState.value.trackId)
        assertNotNull(h.session.uiState.value.parsed)
        assertEquals(1L, h.session.uiState.value.selectedCandidateId)
        assertEquals(1L, h.session.uiState.value.candidates.single().id)
        assertNotNull(h.repository.stored[a.lyricsOwnKey()])
        assertNull(h.repository.stored["album:7"])

        h.repository.onlineResults = emptyList()
        h.controller.update(playbackState(b))
        pump()

        assertEquals(b.id, h.session.uiState.value.trackId)
        assertNull(h.session.uiState.value.parsed)
        assertEquals("暂无歌词", h.session.uiState.value.errorMessage)
        assertNull(h.repository.stored[b.lyricsOwnKey()])
        handle.close()
    }

    @Test
    fun lateAutoSaveForBlankUid_doesNotLeakToNextTrack() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "同名单曲", startMs = 180_000L)
        val h = harness(playbackState(a))
        h.repository.onlineResults = listOf(albumCandidate())
        h.repository.saveGate = CompletableDeferred()
        val handle = h.session.acquire()
        pump()
        assertEquals(1, h.repository.saveCalls)

        h.repository.onlineResults = emptyList()
        h.controller.update(playbackState(b))
        pump()
        assertEquals(b.id, h.session.uiState.value.trackId)
        assertNull(h.session.uiState.value.parsed)

        h.repository.saveGate?.complete(Unit)
        pump()

        assertEquals(b.id, h.session.uiState.value.trackId)
        assertNull(h.session.uiState.value.parsed)
        assertNotNull(h.repository.stored[a.lyricsOwnKey()])
        assertNull(h.repository.stored[b.lyricsOwnKey()])
        handle.close()
    }

    @Test
    fun blankUid_legacySharedLocalLyricsRemainReadable() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = stored(
            raw = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
        ).copy(isManual = true)
        val handle = h.session.acquire()
        pump()

        assertEquals(a.id, h.session.uiState.value.trackId)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)
        assertEquals(2, h.repository.getStoredCalls)
        handle.close()
    }

    @Test
    fun blankUid_legacyAutoRowIsNotReused() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = StoredLyrics(
            trackUid = "album:7",
            rawLyrics = "[00:01.00]旧自动匹配",
            sourceType = LyricSourceType.ONLINE,
            sourceName = "旧来源",
            isManual = false,
            suppressed = false,
        )
        h.repository.onlineResults = emptyList()
        val handle = h.session.acquire()
        pump()

        assertNull(h.session.uiState.value.parsed)
        assertEquals("暂无歌词", h.session.uiState.value.errorMessage)
        assertEquals(
            listOf("同名单曲" to "UP 主", "同名单曲" to "测试专辑", "同名单曲" to ""),
            h.repository.queries,
        )
        handle.close()
    }

    @Test
    fun manualCandidateOnLegacyManualRow_doesNotRewriteSharedRow() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "同名单曲", startMs = 180_000L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = StoredLyrics(
            trackUid = "album:7",
            rawLyrics = "[00:01.00]旧手选",
            sourceType = LyricSourceType.ONLINE,
            sourceName = "旧来源",
            isManual = true,
            suppressed = false,
        )
        val handle = h.session.acquire()
        pump()
        assertEquals("旧手选", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)

        h.session.selectCandidate(albumCandidate("[00:01.00]新手选"))
        pump()
        assertEquals("新手选", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        assertEquals("[00:01.00]旧手选", h.repository.stored["album:7"]?.rawLyrics)
        assertEquals("[00:01.00]新手选", h.repository.stored[a.lyricsOwnKey()]?.rawLyrics)

        h.session.adjustOffset(500)
        pump()
        assertEquals(a.lyricsOwnKey() to 500L, h.repository.delayUpdates.last())
        assertNull(h.repository.stored["album:7"]?.delayMs?.takeIf { it != 0L })

        h.controller.update(playbackState(b))
        pump()
        assertEquals("旧手选", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        handle.close()
    }

    @Test
    fun manualCandidateOnSuppressedLegacyLocal_keepsSharedRowClosed() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "同名单曲", startMs = 180_000L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = StoredLyrics(
            trackUid = "album:7",
            rawLyrics = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
            sourceName = "旧本地.lrc",
            isManual = true,
            suppressed = true,
        )
        val handle = h.session.acquire()
        pump()
        assertTrue(h.session.uiState.value.suppressed)

        h.session.selectCandidate(albumCandidate("[00:01.00]新手选"))
        pump()

        assertFalse(h.session.uiState.value.suppressed)
        assertEquals("新手选", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        assertTrue(h.repository.stored["album:7"]?.suppressed == true)
        assertEquals("[00:01.00]旧本地", h.repository.stored["album:7"]?.rawLyrics)
        assertEquals(LyricSourceType.LOCAL_FILE, h.repository.stored[a.lyricsOwnKey()]?.sourceType)

        h.controller.update(playbackState(b))
        pump()
        assertTrue(h.session.uiState.value.suppressed)
        assertNull(h.session.uiState.value.parsed)
        handle.close()
    }

    @Test
    fun deletingLegacyLyricsWhileInactive_marksReload() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = stored(
            raw = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
        ).copy(isManual = true)
        h.repository.onlineResults = emptyList()
        val first = h.session.acquire()
        pump()
        assertNotNull(h.session.uiState.value.parsed)
        first.close()

        h.repository.removeLocal("album:7")
        pump()
        assertNotNull(h.session.uiState.value.parsed)

        val second = h.session.acquire()
        pump()

        assertNull(h.session.uiState.value.parsed)
        assertEquals("暂无歌词", h.session.uiState.value.errorMessage)
        second.close()
    }

    @Test
    fun ownKeyLocalFromBulkImport_doesNotInheritLegacyAlbumPreference() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = stored(
            raw = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
        ).copy(isManual = true)
        h.preferences.online["album:7"] = true
        h.repository.onlineResults = emptyList()
        h.repository.importLocal(
            listOf(LocalLyricsImport(a.lyricsOwnKey(), "[00:01.00]新本地", "new.lrc")),
        )

        val handle = h.session.acquire()
        pump()

        assertFalse(h.session.uiState.value.prefersOnline)
        assertNotNull(h.session.uiState.value.parsed)
        assertEquals("新本地", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        handle.close()
    }

    @Test
    fun legacySourcePreference_isInheritedAndOwnPreferenceOverrides() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "同名单曲", startMs = 0L)
        val h = harness(playbackState(a))
        h.repository.stored["album:7"] = stored(
            raw = "[00:01.00]旧本地",
            sourceType = LyricSourceType.LOCAL_FILE,
        ).copy(isManual = true)
        h.preferences.online["album:7"] = true
        h.repository.onlineResults = emptyList()
        val handle = h.session.acquire()
        pump()
        assertTrue(h.session.uiState.value.prefersOnline)

        h.session.useLocal()
        pump()

        assertFalse(h.session.uiState.value.prefersOnline)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)
        assertFalse(h.preferences.prefersOnline(a.lyricsOwnKey()))
        handle.close()
    }
}
