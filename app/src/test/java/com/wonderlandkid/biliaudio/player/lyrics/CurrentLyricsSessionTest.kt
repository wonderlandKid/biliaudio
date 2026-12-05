package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.LyricsSourcePreferences
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsEntry
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.RepeatMode
import com.wonderlandkid.biliaudio.player.QueueEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CurrentLyricsSessionTest {

    private fun track(
        id: Long,
        uid: String = "uid-$id",
        albumId: Long = 1L,
        title: String = "曲目 $id",
        startMs: Long = id * 180_000L,
    ): Track = Track(
        id = id,
        uid = uid,
        albumId = albumId,
        index = 0,
        title = title,
        startMs = startMs,
        endMs = startMs + 180_000L,
    )

    private fun playbackState(track: Track, positionMs: Long = 0L): PlaybackState {
        val entry = QueueEntry(
            track = track,
            albumId = track.albumId,
            albumTitle = "测试专辑",
            artist = "UP 主",
            coverUrl = "",
            albumDurationMs = track.durationMs,
        )
        return PlaybackState(
            currentTrack = track,
            currentAlbumId = track.albumId,
            queue = listOf(entry),
            currentIndex = 0,
            isPlaying = true,
            positionMs = positionMs,
            trackDurationMs = track.durationMs,
            albumPositionMs = track.startMs + positionMs,
            albumDurationMs = track.durationMs,
        )
    }

    private class FakePreferences : LyricsSourcePreferences {
        val online = mutableMapOf<String, Boolean>()
        override fun prefersOnline(trackUid: String): Boolean = online[trackUid] ?: false
        override fun setPrefersOnline(trackUid: String, prefersOnline: Boolean) {
            online[trackUid] = prefersOnline
        }

        override fun clear(trackUid: String) {
            online.remove(trackUid)
        }
    }

    private class FakeLyricsRepository : LyricsRepository {
        val stored = mutableMapOf<String, StoredLyrics>()
        private val updates = MutableSharedFlow<String>(extraBufferCapacity = 16)
        override val localLyrics: Flow<List<LocalLyricsEntry>> = flowOf(emptyList())
        override val localLyricsUpdates: SharedFlow<String> = updates

        var getStoredCalls = 0
        var searchCalls = 0
        var saveCalls = 0
        var delayUpdates = mutableListOf<Pair<String, Long>>()
        var onlineResults: List<OnlineLyricCandidate> = emptyList()
        var searchGate: CompletableDeferred<Unit>? = null
        var nonCancellableSearch = false

        override suspend fun searchOnline(title: String, artist: String): List<OnlineLyricCandidate> {
            searchCalls++
            if (nonCancellableSearch) {
                return withContext(NonCancellable) {
                    searchGate?.await()
                    onlineResults
                }
            }
            searchGate?.await()
            return onlineResults
        }

        override suspend fun searchLrclib(title: String, album: String, live: Boolean): List<OnlineLyricCandidate> =
            emptyList()

        override suspend fun getStored(trackUid: String): StoredLyrics? {
            getStoredCalls++
            return stored[trackUid]
        }

        override suspend fun save(
            trackUid: String,
            rawLyrics: String,
            sourceType: LyricSourceType,
            sourceName: String,
            delayMs: Long,
            isManual: Boolean,
        ): StoredLyrics {
            saveCalls++
            val existing = stored[trackUid]
            if (sourceType == LyricSourceType.ONLINE && existing?.sourceType == LyricSourceType.LOCAL_FILE) {
                if (isManual && existing.suppressed) {
                    stored[trackUid] = existing.copy(suppressed = false)
                }
                return stored.getValue(trackUid)
            }
            if (!isManual && existing != null && (existing.isManual || existing.suppressed)) {
                return existing
            }
            val entity = StoredLyrics(
                trackUid = trackUid,
                rawLyrics = rawLyrics,
                sourceType = sourceType,
                sourceName = sourceName,
                delayMs = delayMs,
                isManual = isManual,
                suppressed = false,
            )
            stored[trackUid] = entity
            if (sourceType == LyricSourceType.LOCAL_FILE) updates.emit(trackUid)
            return entity
        }

        override suspend fun updateDelay(trackUid: String, delayMs: Long) {
            delayUpdates += trackUid to delayMs
            stored[trackUid]?.let { stored[trackUid] = it.copy(delayMs = delayMs) }
        }

        override suspend fun suppress(trackUid: String) {
            val existing = stored[trackUid]
            stored[trackUid] = existing?.copy(suppressed = true) ?: StoredLyrics(
                trackUid = trackUid,
                rawLyrics = "",
                sourceType = LyricSourceType.NONE,
                sourceName = "",
                suppressed = true,
            )
        }

        override suspend fun restore(trackUid: String) {
            val existing = stored[trackUid] ?: return
            if (existing.sourceType == LyricSourceType.NONE) stored.remove(trackUid)
            else stored[trackUid] = existing.copy(suppressed = false)
        }

        override suspend fun importLocal(entries: List<LocalLyricsImport>) {
            entries.forEach { entry ->
                stored[entry.trackUid] = StoredLyrics(
                    trackUid = entry.trackUid,
                    rawLyrics = entry.rawLyrics,
                    sourceType = LyricSourceType.LOCAL_FILE,
                    sourceName = entry.sourceName,
                    isManual = true,
                )
                updates.emit(entry.trackUid)
            }
        }

        override suspend fun removeLocal(trackUid: String) {
            if (stored.remove(trackUid) != null) updates.emit(trackUid)
        }

        override suspend fun removeLocalBatch(trackUids: Set<String>) {
            trackUids.filter { stored.remove(it) != null }.forEach { updates.emit(it) }
        }
    }

    private class FakePlaybackController(initial: PlaybackState = PlaybackState()) : PlaybackController {
        override val state = MutableStateFlow(initial)

        var seekToTrackMs: Long? = null

        fun update(newState: PlaybackState) {
            state.value = newState
        }

        override fun playAlbum(albumId: Long, startTrackIndex: Int) = Unit
        override fun playTrack(albumId: Long, trackId: Long) = Unit
        override fun playSongs(songs: List<TrackWithAlbum>, startIndex: Int) = Unit
        override fun updateQueuedAlbumInfo(albumId: Long, title: String, artist: String) = Unit
        override fun setTrackTrim(uid: String, level: Int) = Unit
        override suspend fun setLibraryTrackTrim(level: Int): Int = 0
        override fun switchAudioSource(source: PlaybackAudioSource) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekToTrackPosition(positionMs: Long) {
            seekToTrackMs = positionMs
        }

        override fun seekToAlbumPosition(albumPositionMs: Long) = Unit
        override fun jumpToQueueIndex(index: Int) = Unit
        override fun setRepeatMode(mode: RepeatMode) = Unit
        override fun cycleRepeatMode() = Unit
        override fun toggleShuffle() = Unit
        override fun cyclePlaybackMode() = Unit
        override fun dismissError() = Unit
    }

    private class Harness(
        val controller: FakePlaybackController = FakePlaybackController(),
        val repository: FakeLyricsRepository = FakeLyricsRepository(),
        val preferences: FakePreferences = FakePreferences(),
        val session: CurrentLyricsSession,
    )

    private fun TestScope.harness(
        initial: PlaybackState = PlaybackState(),
    ): Harness {
        val controller = FakePlaybackController(initial)
        val repository = FakeLyricsRepository()
        val preferences = FakePreferences()
        val session = CurrentLyricsSession(
            scope = backgroundScope,
            playbackController = controller,
            lyricsRepository = repository,
            sourcePreferences = preferences,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        return Harness(controller, repository, preferences, session)
    }

    /** 先跑当前排队的后台任务，再把测试调度器推到空闲。 */
    private fun TestScope.pump() {
        runCurrent()
        advanceUntilIdle()
    }

    private fun stored(raw: String, sourceType: LyricSourceType = LyricSourceType.ONLINE): StoredLyrics =
        StoredLyrics(
            trackUid = "",
            rawLyrics = raw,
            sourceType = sourceType,
            sourceName = "测试来源",
        )

    // ------------------------------------------------------------------
    // 消费者生命周期
    // ------------------------------------------------------------------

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
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:01.00]第一行\n[00:02.00]第二行")

        val handle = h.session.acquire()
        pump()

        val state = h.session.uiState.value
        assertEquals(t.lyricsStorageKey(), state.trackUid)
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
        h.repository.stored[a.lyricsStorageKey()] = stored("[00:01.00]A")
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
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:01.00]A")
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
        h.repository.stored[a.lyricsStorageKey()] = stored("[00:01.00]A")
        h.repository.stored[b.lyricsStorageKey()] = stored("[00:01.00]B")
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

    // ------------------------------------------------------------------
    // 切换 / 迟到结果 / 空 UID
    // ------------------------------------------------------------------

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
        assertEquals(2, h.repository.getStoredCalls)
        handle.close()
    }

    @Test
    fun oldTrackLateMatch_doesNotOverwriteNewTrack() = runTest {
        val a = track(1)
        val b = track(2)
        val h = harness(playbackState(a))
        // A 没有快照，自动匹配卡在 gate；B 有快照，立即加载。
        h.repository.stored[b.lyricsStorageKey()] = stored("[00:01.00]B")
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

    // ------------------------------------------------------------------
    // 同一状态：来源偏好 / 偏移 / 关闭恢复 / 导入
    // ------------------------------------------------------------------

    @Test
    fun manualOnlineSelection_isSharedAcrossConsumers() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsStorageKey()] = stored(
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
        assertTrue(h.preferences.prefersOnline(t.lyricsStorageKey()))
        first.close()

        val second = h.session.acquire()
        pump()
        assertEquals("歌手 - 在线版", h.session.uiState.value.sourceName)
        assertEquals(0, h.repository.searchCalls)
        second.close()
    }

    @Test
    fun offset_updatesStatePersistsAndSeekUsesIt() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:10.00]行")
        val handle = h.session.acquire()
        pump()

        h.session.adjustOffset(500)
        pump()

        assertEquals(500L, h.session.uiState.value.delayMs)
        assertEquals(t.lyricsStorageKey() to 500L, h.repository.delayUpdates.last())

        h.session.seekToLine(10_000)
        assertEquals(9_500L, h.controller.seekToTrackMs)
        handle.close()
    }

    @Test
    fun suppressThenRestore_reusesStoredLyrics() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:01.00]A")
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
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:01.00]A")
        val first = h.session.acquire()
        pump()
        assertNotNull(h.session.uiState.value.parsed)
        first.close()

        h.repository.removeLocal(t.lyricsStorageKey())
        pump()

        // 无消费者时保留旧状态可读，但不主动搜索。
        assertNotNull(h.session.uiState.value.parsed)
        assertEquals(1, h.repository.getStoredCalls)

        val second = h.session.acquire()
        pump()

        assertEquals(2, h.repository.getStoredCalls)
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

        h.session.importLocal("[00:01.00]导入", "本地.lrc")
        pump()

        assertEquals(LyricSourceType.LOCAL_FILE, h.repository.stored[t.lyricsStorageKey()]?.sourceType)
        assertEquals(1, h.session.uiState.value.parsed?.lines?.size)
        assertEquals("已导入本地歌词", h.session.uiState.value.message)
        handle.close()
    }

    @Test
    fun progressTicks_doNotReloadOrReparse() = runTest {
        val t = track(1)
        val h = harness(playbackState(t))
        h.repository.stored[t.lyricsStorageKey()] = stored("[00:01.00]A")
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
