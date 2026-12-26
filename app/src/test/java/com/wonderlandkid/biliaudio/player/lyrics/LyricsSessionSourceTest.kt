package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class LyricsSessionSourceTest : LyricsSessionFixture() {

    @Test
    fun importTarget_afterTrackSwitch_cancelsWithoutWritingNextTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        h.repository.stored[b.lyricsOwnKey()] = stored("[00:01.00]B")
        val handle = h.session.acquire()
        pump()
        val target = h.session.beginLocalImport()!!

        h.controller.update(playbackState(b))
        pump()
        h.session.importLocal(target, "[00:01.00]A 导入", "a.lrc")
        pump()

        assertEquals("[00:01.00]B", h.repository.stored[b.lyricsOwnKey()]?.rawLyrics)
        assertNull(h.repository.stored[a.lyricsOwnKey()])
        assertFalse(h.preferences.prefersOnline(b.lyricsOwnKey()))
        assertEquals("曲目已切换，已取消导入", h.session.uiState.value.message)
        handle.close()
    }

    @Test
    fun bulkImportOwnKeys_writeIndependentlyAndReplaceSingleImport() = runTest {
        val a = track(1, uid = "", albumId = 7L, title = "A", startMs = 0L)
        val b = track(2, uid = "", albumId = 7L, title = "B", startMs = 180_000L)
        val h = harness(playbackState(a))
        h.repository.importLocal(
            listOf(
                LocalLyricsImport(a.lyricsOwnKey(), "[00:01.00]A 旧", "a1.lrc"),
                LocalLyricsImport(b.lyricsOwnKey(), "[00:01.00]B", "b.lrc"),
            ),
        )
        val handle = h.session.acquire()
        pump()
        assertEquals("A 旧", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)

        h.controller.update(playbackState(b))
        pump()
        assertEquals("B", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)

        // 专辑批量导入替换 A 的单曲导入：必须写同一个 own key。
        h.repository.importLocal(listOf(LocalLyricsImport(a.lyricsOwnKey(), "[00:01.00]A 新", "a2.lrc")))
        h.controller.update(playbackState(a))
        pump()
        assertEquals("A 新", (h.session.uiState.value.parsed!!.lines.single() as LyricItem.NormalLyric).content)
        handle.close()
    }

    @Test
    fun replacingEmptyOnlineSnapshotRetainsOffset() = runTest {
        val t = track(1, title = "同名单曲")
        val h = harness(playbackState(t))
        h.repository.stored[t.uid] = stored("").copy(delayMs = -850)
        h.repository.onlineResults = listOf(albumCandidate())
        val handle = h.session.acquire()
        pump()

        assertEquals(1L, h.session.uiState.value.selectedCandidateId)
        assertEquals(-850L, h.session.uiState.value.delayMs)
        assertEquals(-850L, h.repository.stored.getValue(t.uid).delayMs)
        handle.close()
    }

    @Test
    fun manualOnlineSelection_isSharedAcrossConsumers() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored(
            raw = "[00:01.00]本地",
            sourceType = LyricSourceType.LOCAL_FILE,
        )
        val candidate = OnlineLyricCandidate(
            id = 9,
            name = "在线版",
            artist = "歌手",
            durationSec = 180,
            rawLyrics = "[00:01.00]在线",
        )
        val first = h.session.acquire()
        pump()
        assertEquals("测试来源", h.session.uiState.value.sourceName)

        h.session.selectCandidate(candidate)
        pump()
        assertEquals("歌手 - 在线版", h.session.uiState.value.sourceName)
        assertTrue(h.preferences.prefersOnline(t.lyricsOwnKey()))
        assertEquals(candidate.id, h.preferences.candidateId(t.lyricsOwnKey()))
        assertEquals(candidate.id, h.session.uiState.value.selectedCandidateId)
        first.close()

        val second = h.session.acquire()
        pump()
        assertEquals("歌手 - 在线版", h.session.uiState.value.sourceName)
        h.session.useLocal()
        pump()
        assertEquals("[00:01.00]本地", h.session.uiState.value.rawText)
        assertNull(h.session.uiState.value.selectedCandidateId)
        h.session.useOnline()
        pump()
        assertEquals(candidate.id, h.session.uiState.value.selectedCandidateId)
        assertEquals(candidate.rawLyrics, h.session.uiState.value.rawText)
        assertEquals("[00:01.00]本地", h.repository.stored.getValue(t.uid).rawLyrics)
        assertEquals(0, h.repository.searchCalls)
        second.close()
    }

    @Test
    fun suppressThenRestore_reusesStoredLyrics() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]A")
        val handle = h.session.acquire()
        pump()

        h.session.suppress()
        pump()
        assertTrue(h.session.uiState.value.suppressed)
        assertNull(h.session.uiState.value.parsed)

        h.session.restoreAuto()
        pump()

        assertFalse(h.session.uiState.value.suppressed)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)
        handle.close()
    }

    @Test
    fun localChangeWhileInactive_marksReloadForNextConsumer() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsOwnKey()] = stored("[00:01.00]A")
        val first = h.session.acquire()
        pump()
        assertNotNull(h.session.uiState.value.parsed)
        first.close()

        h.repository.removeLocal(t.lyricsOwnKey())
        pump()

        // 无消费者时保留旧状态可读，但不主动搜索。
        assertNotNull(h.session.uiState.value.parsed)
        assertEquals(1, h.repository.getStoredCalls)

        val second = h.session.acquire()
        pump()

        // 记脏后重新激活至少会重读一次；本地更新事件若在激活后才被消费，允许再重载一次。
        assertTrue(h.repository.getStoredCalls >= 2)
        assertNull(h.session.uiState.value.parsed)
        second.close()
    }

    @Test
    fun importLocal_savesThroughSessionAndReloads() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        val handle = h.session.acquire()
        pump()
        assertNotNull(h.session.uiState.value.errorMessage)

        val target = h.session.beginLocalImport()!!
        h.session.importLocal(target, "[00:01.00]导入", "本地.lrc")
        pump()

        assertEquals(LyricSourceType.LOCAL_FILE, h.repository.stored[t.lyricsOwnKey()]?.sourceType)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)
        assertEquals("已导入本地歌词", h.session.uiState.value.message)
        handle.close()
    }
}
