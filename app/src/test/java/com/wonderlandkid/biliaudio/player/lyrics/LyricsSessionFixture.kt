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
import com.wonderlandkid.biliaudio.player.QueueEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class LyricsSessionFixture {

    protected fun track(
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

    protected fun playbackState(track: Track, positionMs: Long = 0L): PlaybackState {
        val entry = QueueEntry(
            track = track,
            albumId = track.albumId,
            albumTitle = "测试专辑",
            artist = "UP 主",
            coverUrl = "",
            albumDurationMs = track.durationMs,
        )
        return PlaybackState(
            queue = listOf(entry),
            currentIndex = 0,
            isPlaying = true,
            positionMs = positionMs,
        )
    }

    protected class FakePreferences : LyricsSourcePreferences {
        private val selected = mutableMapOf<String, Long>()
        override fun candidateId(trackUid: String) = selected[trackUid]
        override fun setCandidateId(trackUid: String, id: Long) {
            selected[trackUid] = id
        }

        val online = mutableMapOf<String, Boolean>()
        override fun preference(trackUid: String): Boolean? = online[trackUid]
        override fun prefersOnline(trackUid: String): Boolean = online[trackUid] ?: false
        override fun setPrefersOnline(trackUid: String, prefersOnline: Boolean) {
            online[trackUid] = prefersOnline
        }
    }

    protected class FakeLyricsRepository : LyricsRepository {
        val stored = mutableMapOf<String, StoredLyrics>()
        private val updates = MutableSharedFlow<String>(extraBufferCapacity = 16)
        override val localLyrics: Flow<List<LocalLyricsEntry>> = flowOf(emptyList())
        override val localLyricsUpdates: SharedFlow<String> = updates

        var failRead = false
        var getStoredCalls = 0
        val queries = mutableListOf<Pair<String, String>>()
        val searchCalls get() = queries.size
        var saveCalls = 0
        var delayUpdates = mutableListOf<Pair<String, Long>>()
        var onlineResults: List<OnlineLyricCandidate> = emptyList()
        var searchGate: CompletableDeferred<Unit>? = null
        var nonCancellableSearch = false
        var saveGate: CompletableDeferred<Unit>? = null
        var restoreGate: CompletableDeferred<Unit>? = null

        override suspend fun searchOnline(title: String, artist: String): List<OnlineLyricCandidate> {
            queries += title to artist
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
            check(!failRead)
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
            saveGate?.let { gate -> withContext(NonCancellable) { gate.await() } }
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
            restoreGate?.let { gate -> withContext(NonCancellable) { gate.await() } }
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

    protected class FakePlaybackController(initial: PlaybackState = PlaybackState()) : PlaybackController {
        override val sessions = kotlinx.coroutines.flow.MutableStateFlow(emptyList<com.wonderlandkid.biliaudio.player.QueueSummary>())
        override fun switchSession(key: String) = Unit
        override fun resumeSession(key: String) = Unit
        override fun removeSession(key: String) = Unit
        override val state = MutableStateFlow(initial)

        var seekToTrackMs: Long? = null

        fun update(newState: PlaybackState) {
            state.value = newState
        }

        override fun playAlbum(albumId: Long, startTrackIndex: Int) = Unit
        override fun playTrack(albumId: Long, trackId: Long) = Unit
        override fun playArtistAlbums(name: String, albums: List<com.wonderlandkid.biliaudio.data.model.Album>) = Unit
        override fun editQueue(expected: List<QueueEntry>, entries: List<QueueEntry>) = Unit
        override fun renameQueue(key: String, name: String) = Unit
        override suspend fun addMusic(key: String?, name: String, songs: List<TrackWithAlbum>, next: Boolean) = false
        override fun playSongs(songs: List<TrackWithAlbum>, startIndex: Int) = Unit
        override fun updateQueuedAlbumInfo(albumId: Long, title: String, artist: String) = Unit
        override fun switchAudioSource(source: PlaybackAudioSource) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekToTrackPosition(positionMs: Long) {
            seekToTrackMs = positionMs
        }

        override fun previewDraft(draft: com.wonderlandkid.biliaudio.player.DraftPlayback) = Unit
        override fun finishPreview(owner: String, saved: Boolean) = Unit
        override fun jumpToQueueIndex(index: Int) = Unit
        override fun cyclePlaybackMode() = Unit
        override fun dismissError() = Unit
    }

    protected class Harness(
        val controller: FakePlaybackController = FakePlaybackController(),
        val repository: FakeLyricsRepository = FakeLyricsRepository(),
        val preferences: FakePreferences = FakePreferences(),
        val session: CurrentLyricsSession,
    )

    protected fun TestScope.harness(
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
    protected fun TestScope.pump() {
        runCurrent()
        advanceUntilIdle()
    }

    protected fun onlineCandidate(id: Long, name: String, raw: String) = OnlineLyricCandidate(
        id = id, name = name, artist = "歌手", durationSec = 180, rawLyrics = raw,
    )

    protected fun albumCandidate(raw: String = "[00:01.00]匹配行"): OnlineLyricCandidate =
        OnlineLyricCandidate(
            id = 1,
            name = "同名单曲",
            artist = "歌手",
            album = "测试专辑",
            durationSec = 180,
            rawLyrics = raw,
        )

    protected fun lyricLine(timeMs: Long): LyricItem =
        LyricItem.NormalLyric(content = "行$timeMs", time = timeMs, key = "l$timeMs")

    protected fun stored(raw: String, sourceType: LyricSourceType = LyricSourceType.ONLINE): StoredLyrics =
        StoredLyrics(
            trackUid = "",
            rawLyrics = raw,
            sourceType = sourceType,
            sourceName = "测试来源",
        )
}
