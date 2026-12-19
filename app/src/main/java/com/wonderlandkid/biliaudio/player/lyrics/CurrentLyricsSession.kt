package com.wonderlandkid.biliaudio.player.lyrics

import androidx.compose.runtime.Immutable
import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.lyrics.LyricsSourcePreferences
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.lyrics.LyricsText
import com.wonderlandkid.biliaudio.data.lyrics.lyricsLegacyKey
import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 当前曲歌词的共享状态（播放页与后续桌面歌词共用同一份）。
 *
 * 只有 [CurrentLyricsSession] 会加载、自动匹配和写库；消费者只读 [uiState]，避免两处各自搜索。
 * 数据流与匹配规则见 docs/LYRICS.md；生命周期与验收见 docs/DESKTOP_LYRICS_PLAN.md CP2。
 */
@Immutable
data class LyricsUiState(
    val trackUid: String = "",
    val trackId: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val parsed: ParsedLyrics? = null,
    val rawText: String = "",
    val sourceType: LyricSourceType = LyricSourceType.NONE,
    val sourceName: String = "",
    val localSourceName: String? = null,
    val prefersOnline: Boolean = false,
    val isManual: Boolean = false,
    val delayMs: Long = 0L,
    val suppressed: Boolean = false,
    val candidates: List<OnlineLyricCandidate> = emptyList(),
    val selectedCandidateId: Long? = null,
    val recommendedCandidateId: Long? = null,
    val candidateFormats: Map<Long, String> = emptyMap(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
)

/** 歌词时间推进所需的播放状态（不含解析结果，避免进度 tick 触发歌词重建）。 */
@Immutable
data class LyricsPlaybackState(
    val trackUid: String = "",
    val trackId: Long = 0L,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val trackDurationMs: Long = 0L,
    /** 与播放位置一起发布的离散事件序号；变化时歌词时钟允许直接回退重锚。 */
    val positionDiscontinuitySeq: Long = 0L,
)

/**
 * 当前曲目的完整身份：`Track.uid` 为空时存储键会回退到 `album:<id>`，
 * 因此迟到结果必须比对整个 key（含 trackId/startMs），不能只看存储键。
 */
internal data class LyricsTrackKey(
    val uid: String,
    val legacyUid: String?,
    val trackId: Long,
    val startMs: Long,
    val title: String,
    val artist: String,
    val albumTitle: String,
    val durationMs: Long,
) {
    val isLive: Boolean get() = LyricsMatcher.isLive(title) || LyricsMatcher.isLive(albumTitle)
}

/** 从播放状态生成当前歌词身份；队列项提供展示用艺术家/专辑。 */
internal fun PlaybackState.toLyricsTrackKey(): LyricsTrackKey {
    val track = currentTrack.takeIf { previewOwner == null }
    val entry = queue.getOrNull(currentIndex)
    return LyricsTrackKey(
        uid = track?.lyricsOwnKey().orEmpty(),
        legacyUid = track?.lyricsLegacyKey(),
        trackId = track?.id ?: 0L,
        startMs = track?.startMs ?: 0L,
        title = track?.title.orEmpty(),
        artist = entry?.artist?.takeIf { it.isNotBlank() } ?: entry?.albumTitle.orEmpty(),
        albumTitle = entry?.albumTitle.orEmpty(),
        durationMs = track?.durationMs?.takeIf { it > 0L } ?: trackDurationMs,
    )
}

/** 歌词状态与播放状态是否属于同一曲目（不同曲目即使位置/播放标志相同也不能配对）。 */
internal fun LyricsUiState.matchesPlayback(playback: LyricsPlaybackState): Boolean =
    trackId != 0L && trackId == playback.trackId

/**
 * 本地导入发起时的目标快照：文件选择/读取期间切歌时，用它判断是否还允许写入。
 * UI 只负责持有并原样传回，不读取内部字段。
 */
class LyricsImportTarget internal constructor(
    internal val key: LyricsTrackKey,
    internal val delayMs: Long,
)

/**
 * 进程级当前曲歌词会话。
 *
 * - 单飞加载：只有这里读仓库/在线匹配/写库，页面和桌面消费者共享 [uiState]；
 * - 按需激活：[acquire] 的消费者为 0 时停止跟踪播放与加载，本地歌词变更只记脏、不搜索；
 *   状态保留，最后一个消费者退出后仍可读取，重新激活时再补加载；
 * - 迟到校验：generation + 完整 [LyricsTrackKey]，空 UID 曲目不会被同专辑其他曲目误认。
 */
class CurrentLyricsSession(
    private val scope: CoroutineScope,
    private val playbackController: PlaybackController,
    private val lyricsRepository: LyricsRepository,
    private val sourcePreferences: LyricsSourcePreferences,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val _uiState = MutableStateFlow(LyricsUiState())
    val uiState: StateFlow<LyricsUiState> = _uiState.asStateFlow()

    val playback: StateFlow<LyricsPlaybackState> = playbackController.state
        .map { state -> state.toLyricsPlaybackState() }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = playbackController.state.value.toLyricsPlaybackState(),
        )

    private val lock = Any()
    private var consumers = 0
    private var trackingJob: Job? = null
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var generation = 0L
    private var currentKey: LyricsTrackKey? = null
    private var loadedKey: LyricsTrackKey? = null
    private var needsReload = false
    private var activeStoredUid: String? = null
    private var skipNextLocalUpdateUid: String? = null

    /** 已展示过的手动在线候选（按存储键缓存，仅本进程；与 Room 快照分离）。 */
    private val sessionCandidates = object : LinkedHashMap<String, OnlineLyricCandidate>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OnlineLyricCandidate>?): Boolean =
            size > 8
    }

    private var cachedRaw: String? = null
    private var cachedParsed: ParsedLyrics? = null

    init {
        // 本地歌词可能被「歌词管理」等页面在播放页收起后修改/删除：
        // 无消费者时只记脏，不发起加载或在线匹配；下次 acquire 再补。
        scope.launch {
            lyricsRepository.localLyricsUpdates.collect { uid ->
                if (uid == skipNextLocalUpdateUid) {
                    // 手选在线时把共享本地行复制到 own key 会触发一次本地更新；
                    // 该事件由 selectCandidate 自己消费，不能抢先重载成旧本地歌词。
                    skipNextLocalUpdateUid = null
                    return@collect
                }
                val key = currentKey ?: return@collect
                if (uid != key.uid && uid != key.legacyUid) return@collect
                if (hasConsumers()) load(key, keepMessage = true) else needsReload = true
            }
        }
    }

    /**
     * 注册一个消费者。返回的句柄必须在消费者结束时关闭；重复关闭无副作用。
     * 第一个消费者激活加载，最后一个关闭后停止跟踪（已展示状态保留）。
     */
    fun acquire(): AutoCloseable {
        synchronized(lock) {
            consumers++
            if (consumers == 1) startTrackingLocked()
        }
        return object : AutoCloseable {
            private var closed = false

            override fun close() {
                if (closed) return
                closed = true
                release()
            }
        }
    }

    private fun hasConsumers(): Boolean = synchronized(lock) { consumers > 0 }

    private fun release() {
        synchronized(lock) {
            if (consumers == 0) return
            consumers--
            if (consumers > 0) return
            trackingJob?.cancel()
            trackingJob = null
            val state = _uiState.value
            if (state.isLoading || state.isSearching || loadJob?.isActive == true || searchJob?.isActive == true) {
                needsReload = true
            }
            loadJob?.cancel()
            loadJob = null
            searchJob?.cancel()
            searchJob = null
        }
    }

    private fun startTrackingLocked() {
        trackingJob?.cancel()
        trackingJob = scope.launch {
            playbackController.state
                .map { state -> state.toLyricsTrackKey() }
                .distinctUntilChanged()
                .collect { key -> onCurrentTrackChanged(key) }
        }
    }

    private fun onCurrentTrackChanged(key: LyricsTrackKey) {
        if (key.uid.isBlank()) {
            clearTrack(key)
            return
        }
        if (!needsReload && key == currentKey && key == loadedKey) return
        load(key)
    }

    private fun clearTrack(key: LyricsTrackKey) {
        generation++
        loadJob?.cancel()
        searchJob?.cancel()
        currentKey = key
        loadedKey = key
        needsReload = false
        activeStoredUid = null
        _uiState.value = LyricsUiState(isLoading = false)
    }

    // ------------------------------------------------------------------
    // 切歌 / 加载
    // ------------------------------------------------------------------

    private fun load(key: LyricsTrackKey, keepMessage: Boolean = false) {
        // 用户主动写入（导入/恢复/来源切换）可能在最后一个消费者退出后才完成：
        // 零消费者时只记脏，不在后台重新加载或发起在线匹配。
        if (!hasConsumers()) {
            needsReload = true
            return
        }
        generation++
        val version = generation
        loadJob?.cancel()
        searchJob?.cancel()
        currentKey = key
        loadedKey = key
        needsReload = false
        activeStoredUid = null
        _uiState.value = LyricsUiState(
            trackUid = key.uid,
            trackId = key.trackId,
            title = key.title,
            artist = key.artist,
            isLoading = true,
            message = _uiState.value.message.takeIf { keepMessage },
        )
        loadJob = scope.launch {
            try {
                resolveLyrics(key, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "load lyrics failed: ${e.javaClass.simpleName}: ${e.message}", e)
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        errorMessage = it.errorMessage ?: "歌词加载失败，请重试",
                    )
                }
            }
        }
    }

    /**
     * 读本曲快照：自己的键优先；空 UID 历史曲目再回退 `album:<id>`，
     * 但该共享行只有用户资产（手动选择/本地导入/已关闭）才复用；
     * 旧版本的自动匹配行归属不明，直接忽略，避免同专辑曲目串歌词。
     */
    private suspend fun readStored(key: LyricsTrackKey): Pair<StoredLyrics, String>? {
        val own = withContext(ioDispatcher) {
            runCatching { lyricsRepository.getStored(key.uid) }.getOrNull()
        }
        if (own != null) return own to key.uid
        val legacyUid = key.legacyUid ?: return null
        val legacy = withContext(ioDispatcher) {
            runCatching { lyricsRepository.getStored(legacyUid) }.getOrNull()
        } ?: return null
        return if (legacy.isManual || legacy.suppressed || legacy.sourceType == LyricSourceType.LOCAL_FILE) {
            legacy to legacyUid
        } else {
            null
        }
    }

    private suspend fun resolveLyrics(key: LyricsTrackKey, version: Long) {
        val storedEntry = readStored(key)
        if (!isCurrent(version, key)) return
        activeStoredUid = storedEntry?.second
        val stored = storedEntry?.first

        val local = stored?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
        val ownPreference = sourcePreferences.preference(key.uid)
        // 旧 album 偏好只服务于「当前读到的就是旧共享行」；
        // 本曲自己的本地行（例如批量导入）不能继承旧专辑的在线优先值。
        val legacyPreference = key.legacyUid
            ?.takeIf { activeStoredUid == it }
            ?.let(sourcePreferences::preference)
        val prefersOnline = local != null && (ownPreference ?: legacyPreference ?: false)
        updateIfCurrent(version, key) {
            it.copy(localSourceName = local?.sourceName, prefersOnline = prefersOnline, delayMs = stored?.delayMs ?: 0L)
        }

        if (stored != null && stored.suppressed) {
            updateIfCurrent(version, key) {
                it.copy(
                    isLoading = false,
                    parsed = null,
                    rawText = "",
                    sourceType = stored.sourceType,
                    sourceName = stored.sourceName,
                    isManual = stored.isManual,
                    delayMs = stored.delayMs,
                    suppressed = true,
                    errorMessage = null,
                )
            }
            return
        }

        val wrongLiveVersion = key.isLive && stored?.sourceType == LyricSourceType.ONLINE &&
            !stored.isManual && !LyricsMatcher.isLive(stored.sourceName)
        if (!prefersOnline && !wrongLiveVersion && stored != null && stored.rawLyrics.isNotBlank()) {
            val parsed = parseOnDefault(stored.rawLyrics)
            if (!isCurrent(version, key)) return
            if (parsed.lines.isNotEmpty()) {
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        parsed = parsed,
                        rawText = stored.rawLyrics,
                        selectedCandidateId = sourcePreferences.candidateId(key.uid)
                            .takeIf { stored.sourceType == LyricSourceType.ONLINE },
                        sourceType = stored.sourceType,
                        sourceName = stored.sourceName,
                        isManual = stored.isManual,
                        delayMs = stored.delayMs,
                        suppressed = false,
                        errorMessage = null,
                    )
                }
                return
            }
            Diag.log(TAG, "stored lyrics parse empty uid=${key.uid}, will search online")
        }

        if (prefersOnline) {
            val candidate = sessionCandidates[key.uid]
            if (candidate != null) {
                val parsed = parseOnDefault(candidate.rawLyrics)
                if (parsed.lines.isNotEmpty()) {
                    updateIfCurrent(version, key) {
                        it.copy(
                            isLoading = false,
                            parsed = parsed,
                            rawText = candidate.rawLyrics,
                            selectedCandidateId = candidate.id,
                            sourceType = LyricSourceType.ONLINE,
                            sourceName = candidate.sourceLabel(),
                            isManual = true,
                            candidates = listOf(candidate),
                            candidateFormats = mapOf(candidate.id to parsed.formatLabel()),
                        )
                    }
                    return
                }
                sessionCandidates.remove(key.uid)
            }
        }

        // 无快照（或快照解析失败）→ 自动在线匹配
        updateIfCurrent(version, key) { it.copy(isSearching = true) }
        searchAndApplyAuto(key, version)
    }

    /**
     * 自动在线匹配：清洗标题（去掉分曲序号/「专辑_01_」前缀）→ 搜索 → 按时长/标题挑最佳候选 →
     * 保存并解析。艺术家可能是 UP 主，需要保留纯曲名兜底。
     */
    private suspend fun searchAndApplyAuto(key: LyricsTrackKey, version: Long) {
        val pool = searchCandidatePool(key)
        if (!isCurrent(version, key)) return

        if (pool.failed && pool.candidates.isEmpty()) {
            updateIfCurrent(version, key) {
                it.copy(
                    isLoading = false,
                    isSearching = false,
                    candidates = emptyList(),
                    searchError = "歌词搜索失败，请稍后重试",
                    errorMessage = "歌词搜索失败，请稍后重试",
                )
            }
            return
        }

        val candidates = pool.candidates
        val preferred = if (_uiState.value.prefersOnline) sourcePreferences.candidateId(key.uid) else null
        val restored = candidates.firstOrNull { it.id == preferred }
        val matched = restored ?: pool.matched
        if (matched != null) {
            val parsed = parseOnDefault(matched.rawLyrics)
            if (!isCurrent(version, key)) return
            if (parsed.lines.isNotEmpty()) {
                val saved = withContext(ioDispatcher) {
                    runCatching {
                        lyricsRepository.save(
                            trackUid = key.uid,
                            rawLyrics = matched.rawLyrics,
                            sourceType = LyricSourceType.ONLINE,
                            sourceName = matched.sourceLabel(),
                            isManual = false,
                        )
                    }.getOrNull()
                }
                if (!isCurrent(version, key)) return
                activeStoredUid = key.uid
                if (saved?.sourceType == LyricSourceType.ONLINE && saved.rawLyrics == matched.rawLyrics) {
                    sourcePreferences.setCandidateId(key.uid, matched.id)
                }
                Diag.log(TAG, "auto matched uid=${key.uid} source=${matched.sourceLabel()}")
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        parsed = parsed,
                        rawText = matched.rawLyrics,
                        selectedCandidateId = matched.id,
                        candidateFormats = pool.formats,
                        recommendedCandidateId = pool.matched?.id,
                        sourceType = LyricSourceType.ONLINE,
                        sourceName = matched.sourceLabel(),
                        isManual = restored != null,
                        delayMs = saved?.delayMs ?: it.delayMs,
                        suppressed = false,
                        candidates = candidates,
                        searchError = null,
                        errorMessage = null,
                    )
                }
                return
            }
        }

        updateIfCurrent(version, key) {
            it.copy(
                isLoading = false,
                isSearching = false,
                candidates = candidates,
                candidateFormats = pool.formats,
                searchError = null,
                errorMessage = when {
                    candidates.isEmpty() -> "暂无歌词"
                    else -> "没有匹配到合适的歌词"
                },
            )
        }
    }

    /**
     * 曲名召回后用现有专辑和时长判断版本；信息不足时才按曲名和专辑补搜。
     */
    private suspend fun searchCandidatePool(key: LyricsTrackKey): CandidatePoolResult {
        val cleanedTitle = LyricsText.cleanTitle(key.title).ifBlank { key.title.trim() }
        val rawTitle = key.title.trim()
        val live = key.isLive
        val artist = key.artist.trim().takeUnless { it == key.albumTitle }.orEmpty()
        val title = if (live && !LyricsMatcher.isLive(cleanedTitle)) "$cleanedTitle Live" else cleanedTitle
        val queries = linkedSetOf(title to artist, rawTitle to artist)
        if (key.albumTitle.isNotBlank()) queries.add(title to key.albumTitle)
        queries.add(title to "")
        val merged = LinkedHashMap<Long, OnlineLyricCandidate>()
        val formats = mutableMapOf<Long, String>()
        val quality = mutableMapOf<Long, Int>()
        suspend fun collect(results: List<OnlineLyricCandidate>) {
            for (candidate in results) {
                if (candidate.id in merged) continue
                val parsed = parseOnDefault(candidate.rawLyrics)
                if (parsed.isEmpty) continue
                merged[candidate.id] = candidate
                formats[candidate.id] = parsed.formatLabel()
                quality[candidate.id] = (if (parsed.hasTranslation()) 2 else 0) +
                    (if (parsed.lines.any { it is LyricItem.WordsLyric }) 1 else 0)
            }
        }
        fun bestMatch() = LyricsMatcher.bestMatch(
            merged.values.toList(), cleanedTitle, key.durationMs, live, key.albumTitle, artist, quality,
        )

        var failed = false
        var matched: OnlineLyricCandidate? = null
        for ((index, request) in queries.withIndex()) {
            val (query, hint) = request
            val results = withContext(ioDispatcher) {
                try {
                    lyricsRepository.searchOnline(query, hint)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    Diag.log(TAG, "search online failed q=$query: ${e.javaClass.simpleName}: ${e.message}", e)
                    emptyList()
                }
            }
            collect(results)
            matched = bestMatch()
            if (matched != null && (matched.artist.equals(artist, true) ||
                    LyricsMatcher.isConfidentAlbumMatch(matched, cleanedTitle, key.durationMs, key.albumTitle)) &&
                ((quality[matched.id] ?: 0) >= 2 || hint == key.albumTitle)
            ) break
            if (index < queries.size - 1) {
                Diag.log(TAG, "no confident match, retry title query uid=${key.uid}")
            }
        }
        val album = key.albumTitle.trim()
        val fallbackTitle = if (live) LyricsMatcher.liveBaseTitle(cleanedTitle) else cleanedTitle
        if (fallbackTitle.isNotBlank() && album.isNotEmpty() &&
            !LyricsMatcher.isConfidentAlbumMatch(matched, cleanedTitle, key.durationMs, album)
        ) {
            Diag.log(TAG, "try album lyrics search uid=${key.uid}")
            val extra = withContext(ioDispatcher) {
                lyricsRepository.searchLrclib(fallbackTitle, album, live)
            }
            collect(extra)
            matched = bestMatch()
        }
        if (live && matched == null && fallbackTitle.isNotBlank()) {
            val extra = withContext(ioDispatcher) {
                lyricsRepository.searchLrclib(fallbackTitle, album = "", live = true)
            }
            collect(extra)
            matched = bestMatch()
        }
        // 同一份歌词优先显示已选版本，其次保留最匹配的版本。
        val state = _uiState.value
        val selected = when {
            state.prefersOnline -> merged[sourcePreferences.candidateId(key.uid)]
            state.sourceType == LyricSourceType.ONLINE -> merged[state.selectedCandidateId]
            else -> null
        }
        val candidates = (listOfNotNull(selected, matched) + merged.values).distinctBy { it.rawLyrics.trim() }
        return CandidatePoolResult(candidates, matched, failed, formats)
    }

    private data class CandidatePoolResult(
        val candidates: List<OnlineLyricCandidate>,
        val matched: OnlineLyricCandidate?,
        val failed: Boolean,
        val formats: Map<Long, String>,
    )

    // ------------------------------------------------------------------
    // 用户动作：来源 / 偏移 / 播放控制
    // ------------------------------------------------------------------

    /** 手动重新搜索在线歌词（不清空当前已展示的歌词）。 */
    fun searchOnline(manual: Boolean = true) {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        val version = generation
        if (_uiState.value.trackId != key.trackId) return
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearching = true,
                searchError = null,
                isLoading = manual && it.parsed == null && !it.suppressed,
            )
        }
        searchJob = scope.launch {
            try {
                val pool = searchCandidatePool(key)
                if (!isCurrent(version, key)) return@launch
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        candidates = pool.candidates,
                        candidateFormats = pool.formats,
                        recommendedCandidateId = pool.matched?.id,
                        selectedCandidateId = it.selectedCandidateId ?: pool.candidates.firstOrNull { row ->
                            it.sourceType == LyricSourceType.ONLINE && row.rawLyrics == it.rawText
                        }?.id,
                        searchError = if (pool.failed && pool.candidates.isEmpty()) "歌词搜索失败，请稍后重试" else null,
                        errorMessage = if (pool.failed && pool.candidates.isEmpty()) {
                            it.errorMessage ?: "歌词搜索失败，请稍后重试"
                        } else if (pool.candidates.isEmpty() && it.parsed == null) {
                            "暂无歌词"
                        } else {
                            it.errorMessage
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "manual search failed uid=${key.uid}: ${e.javaClass.simpleName}: ${e.message}", e)
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        searchError = "歌词搜索失败，请稍后重试",
                    )
                }
            }
        }
    }

    /** 用户在来源面板选中某个在线候选：保存为手动歌词（清掉关闭状态）并立即展示。 */
    fun selectCandidate(candidate: OnlineLyricCandidate) {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        val uid = key.uid
        val delayMs = _uiState.value.delayMs
        val version = ++generation
        loadJob?.cancel()
        searchJob?.cancel()
        loadJob = scope.launch {
            try {
                val parsed = parseOnDefault(candidate.rawLyrics)
                if (parsed.lines.isEmpty()) {
                    updateIfCurrent(version, key) {
                        it.copy(isLoading = false, isSearching = false, message = "歌词为空或无法解析")
                    }
                    return@launch
                }
                if (!isCurrent(version, key)) return@launch

                // 当前读的是旧共享本地行时，先把本地原文复制到本曲 own key，
                // 再记录在线偏好/候选；绝不 resume 旧共享行，避免解除其他曲目的关闭状态。
                val activeUid = activeStoredUid
                val sharedLocal = activeUid
                    ?.takeIf { it != uid }
                    ?.let { storageUid ->
                        withContext(ioDispatcher) {
                            runCatching { lyricsRepository.getStored(storageUid) }.getOrNull()
                        }
                    }
                    ?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE && it.rawLyrics.isNotBlank() }

                if (sharedLocal != null) skipNextLocalUpdateUid = uid
                val saved = withContext(ioDispatcher) {
                    if (sharedLocal != null) {
                        lyricsRepository.save(
                            trackUid = uid,
                            rawLyrics = sharedLocal.rawLyrics,
                            sourceType = LyricSourceType.LOCAL_FILE,
                            sourceName = sharedLocal.sourceName,
                            delayMs = sharedLocal.delayMs,
                            isManual = true,
                        )
                    } else {
                        lyricsRepository.save(
                            trackUid = uid,
                            rawLyrics = candidate.rawLyrics,
                            sourceType = LyricSourceType.ONLINE,
                            sourceName = candidate.sourceLabel(),
                            delayMs = delayMs,
                            isManual = true,
                        )
                    }
                }
                if (!isCurrent(version, key)) return@launch
                activeStoredUid = uid
                val local = saved.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
                if (local != null) {
                    sessionCandidates[uid] = candidate
                    sourcePreferences.setPrefersOnline(uid, true)
                }
                sourcePreferences.setCandidateId(uid, candidate.id)
                Diag.log(TAG, "manual select uid=$uid source=${candidate.sourceLabel()}")
                updateIfCurrent(version, key) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        parsed = parsed,
                        rawText = candidate.rawLyrics,
                        selectedCandidateId = candidate.id,
                        sourceType = LyricSourceType.ONLINE,
                        sourceName = candidate.sourceLabel(),
                        localSourceName = local?.sourceName,
                        prefersOnline = local != null,
                        isManual = true,
                        delayMs = saved.delayMs,
                        suppressed = false,
                        errorMessage = null,
                        message = "已切换歌词来源",
                    )
                }
            } catch (e: CancellationException) {
                skipNextLocalUpdateUid = null
                throw e
            } catch (e: Exception) {
                skipNextLocalUpdateUid = null
                Diag.log(TAG, "select candidate failed", e)
                updateIfCurrent(version, key) {
                    it.copy(isLoading = false, isSearching = false, message = "歌词保存失败，请重试")
                }
            }
        }
    }

    /** 调整歌词偏移（毫秒，正数 = 歌词提前显示），立即生效并持久化。 */
    fun adjustOffset(deltaMs: Long) {
        val state = _uiState.value
        val key = currentKey ?: return
        if (key.uid.isBlank() || state.trackUid != key.uid || state.trackId != key.trackId) return
        val newDelay = (state.delayMs + deltaMs).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        if (newDelay == state.delayMs) return
        applyOffset(newDelay)
    }

    /** 重置偏移为 0。 */
    fun resetOffset() {
        val state = _uiState.value
        val key = currentKey ?: return
        if (state.delayMs == 0L || state.trackUid != key.uid || state.trackId != key.trackId) return
        applyOffset(0L)
    }

    private fun applyOffset(delayMs: Long) {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        val storageUid = activeStoredUid ?: key.uid
        _uiState.update { it.copy(delayMs = delayMs) }
        scope.launch {
            withContext(ioDispatcher) {
                runCatching { lyricsRepository.updateDelay(storageUid, delayMs) }
            }
        }
    }

    /**
     * 点击歌词行跳转：调用方带上已渲染行的 trackId，切歌后的迟到回调不得改到下一首。
     */
    fun seekToLine(trackId: Long, lineTimeMs: Long) {
        if (trackId == 0L) return
        val state = _uiState.value
        val playback = playbackController.state.value
        if (state.trackId != trackId || playback.currentTrack?.id != trackId) return
        val delayMs = state.delayMs
        val durationMs = playback.trackDurationMs
        val target = (lineTimeMs - delayMs).coerceIn(
            minimumValue = 0L,
            maximumValue = if (durationMs > 0L) durationMs else Long.MAX_VALUE,
        )
        playbackController.seekToTrackPosition(target)
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun next() = playbackController.next()

    fun previous() = playbackController.previous()

    // ------------------------------------------------------------------
    // 本地歌词 / 关闭 / 恢复
    // ------------------------------------------------------------------

    /** 发起导入时绑定当前曲；返回 null 表示没有可导入的曲目。 */
    fun beginLocalImport(): LyricsImportTarget? {
        val key = currentKey ?: return null
        val state = _uiState.value
        if (key.uid.isBlank() || state.trackId != key.trackId) return null
        return LyricsImportTarget(key, state.delayMs)
    }

    /**
     * 保存已由页面读入并校验过的本地歌词文件；本地更新流会触发一次重载。
     * 文件选择/读取期间已切歌时取消并提示，绝不写到下一首的键或偏移上。
     */
    fun importLocal(target: LyricsImportTarget, raw: String, name: String) {
        val key = target.key
        if (currentKey != key || _uiState.value.trackId != key.trackId) {
            notify("曲目已切换，已取消导入")
            return
        }
        scope.launch {
            try {
                sourcePreferences.setPrefersOnline(key.uid, false)
                sessionCandidates.remove(key.uid)
                withContext(ioDispatcher) {
                    lyricsRepository.save(key.uid, raw, LyricSourceType.LOCAL_FILE, name, target.delayMs, isManual = true)
                }
                if (currentKey == key) {
                    activeStoredUid = key.uid
                    _uiState.update { it.copy(message = "已导入本地歌词") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentKey == key) _uiState.update { it.copy(message = e.message ?: "歌词导入失败") }
            }
        }
    }

    fun suppress() {
        val key = currentKey ?: return
        val state = _uiState.value
        if (key.uid.isBlank() || state.trackUid != key.uid || state.trackId != key.trackId) return
        generation++
        loadJob?.cancel()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isLoading = false,
                isSearching = false,
                parsed = null,
                rawText = "",
                suppressed = true,
                errorMessage = null,
                message = "已关闭本曲歌词",
            )
        }
        val storageUid = activeStoredUid ?: key.uid
        scope.launch {
            withContext(ioDispatcher) {
                runCatching { lyricsRepository.suppress(storageUid) }
            }
        }
    }

    fun useLocal() = switchLocalSource(preferOnline = false)

    fun useOnline() = switchLocalSource(preferOnline = true)

    private fun switchLocalSource(preferOnline: Boolean) {
        val key = currentKey ?: return
        val state = _uiState.value
        if (state.localSourceName == null || state.trackUid != key.uid || state.trackId != key.trackId) return
        sourcePreferences.setPrefersOnline(key.uid, preferOnline)
        Diag.log(TAG, "change lyric preference uid=${key.uid} online=$preferOnline")
        if (state.suppressed) restoreAuto() else load(key)
    }

    /** 恢复歌词时保留已导入的原文。 */
    fun restoreAuto() {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        val storageUid = activeStoredUid ?: key.uid
        scope.launch {
            try {
                withContext(ioDispatcher) { lyricsRepository.restore(storageUid) }
                if (currentKey == key) load(key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "restore lyrics failed", e)
                if (currentKey == key) _uiState.update { it.copy(message = "恢复歌词失败，请重试") }
            }
        }
    }

    /** 页面读文件失败等一次性提示（与歌词状态无关）。 */
    fun notify(message: String) {
        _uiState.update { it.copy(message = message) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private fun isCurrent(version: Long, key: LyricsTrackKey): Boolean =
        version == generation && currentKey == key

    private fun updateIfCurrent(
        version: Long,
        key: LyricsTrackKey,
        transform: (LyricsUiState) -> LyricsUiState,
    ) {
        if (isCurrent(version, key)) _uiState.update(transform)
    }

    /** 同一份原文只解析一次；进度 tick 不触发解析。 */
    private suspend fun parseOnDefault(raw: String): ParsedLyrics {
        val cached = cachedParsed
        if (cached != null && cachedRaw == raw) return cached
        val parsed = withContext(ioDispatcher) { LyricsParser.parse(raw) }
        cachedRaw = raw
        cachedParsed = parsed
        return parsed
    }

    private fun PlaybackState.toLyricsPlaybackState(): LyricsPlaybackState =
        LyricsPlaybackState(
            trackUid = currentTrack?.lyricsOwnKey().orEmpty(),
            trackId = currentTrack?.id ?: 0L,
            isPlaying = isPlaying,
            isLoading = isLoading,
            positionMs = positionMs,
            trackDurationMs = trackDurationMs,
            positionDiscontinuitySeq = positionDiscontinuitySeq,
        )

    companion object {
        private const val TAG = "Lyrics"

        /** 偏移允许范围：±30s，避免误操作导致歌词完全错位。 */
        private const val MIN_OFFSET_MS = -30_000L
        private const val MAX_OFFSET_MS = 30_000L
    }
}

/** 在渲染歌词行时绑定曲目 ID；迟到的点击闭包不会读取最新会话状态。 */
internal fun boundLineSeek(session: CurrentLyricsSession, trackId: Long): (Long) -> Unit =
    { lineTimeMs -> session.seekToLine(trackId, lineTimeMs) }

/** 来源面板/顶栏展示用的候选名称。 */
internal fun OnlineLyricCandidate.sourceLabel(): String =
    buildString {
        if (artist.isNotBlank()) append("$artist - ")
        append(name)
        if (!LyricsMatcher.isLive(name) && LyricsMatcher.isLive(album)) append(" · $album")
    }

private fun ParsedLyrics.hasTranslation() = lines.any { it.preferredTranslation() != null }

private fun ParsedLyrics.formatLabel(): String {
    val timing = when {
        lines.any { it is LyricItem.WordsLyric } -> "逐字"
        isSynced -> "同步"
        else -> "文本"
    }
    return if (hasTranslation()) "双语 · $timing" else "原文 · $timing"
}
