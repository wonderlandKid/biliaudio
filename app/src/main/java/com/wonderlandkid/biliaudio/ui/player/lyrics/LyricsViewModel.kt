package com.wonderlandkid.biliaudio.ui.player.lyrics

import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.lyrics.readLocalLyricsFile
import com.wonderlandkid.biliaudio.data.lyrics.LyricsText
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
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
 * 歌词页 UI 状态（不随播放进度 tick 变化，只有歌词/来源/偏移变化时才更新）。
 *
 * @param parsed 解析后的歌词；null = 尚未加载/已关闭/无歌词
 * @param rawText 当前来源的歌词原文（用于来源面板判断「当前使用」）
 * @param candidates 在线歌词候选（自动匹配与手动搜索共用，供来源面板手动切换）
 * @param message 一次性提示（导入结果等），由页面 Snackbar 消费后 [consumeMessage]
 */
@Immutable
data class LyricsUiState(
    val trackUid: String = "",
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
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val message: String? = null,
)

/**
 * 歌词页播放状态（单独暴露，避免播放进度 tick 触发整份歌词重新解析/重建）。
 *
 * @param positionMs 曲内进度（不含歌词偏移）
 */
@Immutable
data class LyricsPlaybackState(
    val trackUid: String = "",
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val trackDurationMs: Long = 0L,
)

/**
 * 歌词页 ViewModel：切歌后先读本机快照，否则在线搜索并自动匹配；用 generation 防止旧结果覆盖新歌。
 * 数据流与匹配规则见 docs/LYRICS.md。
 */
class LyricsViewModel(
    private val playbackController: PlaybackController,
    private val lyricsRepository: LyricsRepository,
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LyricsUiState())
    val uiState: StateFlow<LyricsUiState> = _uiState.asStateFlow()

    /** 播放状态：播放/暂停、进度、时长；与歌词解析结果分离。 */
    val playback: StateFlow<LyricsPlaybackState> = playbackController.state
        .map { state -> state.toLyricsPlaybackState() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = playbackController.state.value.toLyricsPlaybackState(),
        )

    private val onlinePreferences = appContext.getSharedPreferences("lyrics_source", Context.MODE_PRIVATE)
    private val sessionCandidates = LruCache<String, OnlineLyricCandidate>(8)

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var generation = 0L
    private var currentKey: TrackKey? = null

    /** 当前曲目的稳定标识 + 自动匹配所需信息。 */
    private data class TrackKey(
        val uid: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val albumTitle: String,
    ) {
        val isLive get() = LyricsMatcher.isLive(title) || LyricsMatcher.isLive(albumTitle)
    }

    init {
        viewModelScope.launch {
            lyricsRepository.localLyricsUpdates.collect { uid ->
                currentKey?.takeIf { it.uid == uid }?.let { loadTrack(it, keepMessage = true) }
            }
        }
        viewModelScope.launch {
            playbackController.state
                .map { state ->
                    val entry = state.queue.getOrNull(state.currentIndex)
                    val track = state.currentTrack
                    TrackKey(
                        uid = track?.lyricsStorageKey().orEmpty(),
                        title = track?.title.orEmpty(),
                        // B 站专辑艺术家是 UP 主，展示用 QueueEntry.artist，缺失时退回专辑名
                        artist = entry?.artist?.takeIf { it.isNotBlank() }
                            ?: entry?.albumTitle.orEmpty(),
                        albumTitle = entry?.albumTitle.orEmpty(),
                        durationMs = track?.durationMs?.takeIf { it > 0L } ?: state.trackDurationMs,
                    )
                }
                .distinctUntilChanged()
                .collect { key -> loadTrack(key) }
        }
    }

    // ------------------------------------------------------------------
    // 切歌 / 加载
    // ------------------------------------------------------------------

    private fun loadTrack(key: TrackKey, keepMessage: Boolean = false) {
        generation++
        val version = generation
        loadJob?.cancel()
        searchJob?.cancel()
        currentKey = key
        if (key.uid.isBlank()) {
            _uiState.value = LyricsUiState(isLoading = false)
            return
        }
        _uiState.value = LyricsUiState(
            trackUid = key.uid,
            title = key.title,
            artist = key.artist,
            isLoading = true,
            message = _uiState.value.message.takeIf { keepMessage },
        )
        loadJob = viewModelScope.launch {
            try {
                resolveLyrics(key, version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "load lyrics failed: ${e.javaClass.simpleName}: ${e.message}", e)
                updateIfCurrent(version) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        errorMessage = it.errorMessage ?: "歌词加载失败，请重试",
                    )
                }
            }
        }
    }

    private suspend fun resolveLyrics(key: TrackKey, version: Long) {
        val stored = withContext(Dispatchers.IO) {
            runCatching { lyricsRepository.getStored(key.uid) }.getOrNull()
        }
        if (!isCurrent(version)) return

        val local = stored?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
        val prefersOnline = local != null && onlinePreferences.getBoolean(key.uid, false)
        updateIfCurrent(version) {
            it.copy(localSourceName = local?.sourceName, prefersOnline = prefersOnline, delayMs = stored?.delayMs ?: 0L)
        }

        if (stored != null && stored.suppressed) {
            updateIfCurrent(version) {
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
            if (!isCurrent(version)) return
            if (parsed.lines.isNotEmpty()) {
                updateIfCurrent(version) {
                    it.copy(
                        isLoading = false,
                        parsed = parsed,
                        rawText = stored.rawLyrics,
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
            val candidate = sessionCandidates.get(key.uid)
            if (candidate != null) {
                val parsed = parseOnDefault(candidate.rawLyrics)
                updateIfCurrent(version) {
                    it.copy(
                        isLoading = false,
                        parsed = parsed,
                        rawText = candidate.rawLyrics,
                        sourceType = LyricSourceType.ONLINE,
                        sourceName = candidate.sourceLabel(),
                        isManual = true,
                        candidates = listOf(candidate),
                    )
                }
                return
            }
        }

        // 无快照（或快照解析失败）→ 自动在线匹配
        updateIfCurrent(version) { it.copy(isSearching = true) }
        searchAndApplyAuto(key, version)
    }

    /**
     * 自动在线匹配：清洗标题（去掉分曲序号/「专辑_01_」前缀）→ 搜索 → 按时长/标题挑最佳候选 →
     * 保存并解析。专辑艺术家是 UP 主不可靠，因此搜索 artist 传空串。
     */
    private suspend fun searchAndApplyAuto(key: TrackKey, version: Long) {
        val pool = searchCandidatePool(key)
        if (!isCurrent(version)) return

        if (pool.failed && pool.candidates.isEmpty()) {
            updateIfCurrent(version) {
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
        val matched = pool.matched
        if (matched != null) {
            val parsed = parseOnDefault(matched.rawLyrics)
            if (!isCurrent(version)) return
            if (parsed.lines.isNotEmpty()) {
                val saved = withContext(Dispatchers.IO) {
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
                if (!isCurrent(version)) return
                Diag.log(TAG, "auto matched uid=${key.uid} source=${matched.sourceLabel()}")
                updateIfCurrent(version) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        parsed = parsed,
                        rawText = matched.rawLyrics,
                        sourceType = LyricSourceType.ONLINE,
                        sourceName = matched.sourceLabel(),
                        isManual = false,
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

        updateIfCurrent(version) {
            it.copy(
                isLoading = false,
                isSearching = false,
                candidates = candidates,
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
    private suspend fun searchCandidatePool(key: TrackKey): CandidatePoolResult {
        val cleanedTitle = LyricsText.cleanTitle(key.title).ifBlank { key.title.trim() }
        val rawTitle = key.title.trim()
        val live = key.isLive
        val queries = LinkedHashSet<String>().apply {
            if (live && !LyricsMatcher.isLive(cleanedTitle)) add("$cleanedTitle Live")
            add(cleanedTitle)
            if (rawTitle.isNotEmpty() && rawTitle != cleanedTitle) add(rawTitle)
        }
        val merged = LinkedHashMap<Long, OnlineLyricCandidate>()
        fun bestMatch() = LyricsMatcher.bestMatch(merged.values.toList(), cleanedTitle, key.durationMs, live, key.albumTitle)

        var failed = false
        var matched: OnlineLyricCandidate? = null
        for ((index, query) in queries.withIndex()) {
            val results = withContext(Dispatchers.IO) {
                try {
                    lyricsRepository.searchOnline(query, "")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    Diag.log(TAG, "search online failed q=$query: ${e.javaClass.simpleName}: ${e.message}", e)
                    emptyList()
                }
            }
            results.forEach { candidate -> merged.putIfAbsent(candidate.id, candidate) }
            matched = bestMatch()
            if (matched != null) break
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
            lyricsRepository.searchLrclib(fallbackTitle, album, live).forEach { merged.putIfAbsent(it.id, it) }
            matched = bestMatch()
        }
        if (live && matched == null && fallbackTitle.isNotBlank()) {
            lyricsRepository.searchLrclib(fallbackTitle, album = "", live = true)
                .forEach { merged.putIfAbsent(it.id, it) }
            matched = bestMatch()
        }
        val candidates = listOfNotNull(matched) + merged.values.filter { it.id != matched?.id }
        return CandidatePoolResult(candidates, matched, failed)
    }

    private data class CandidatePoolResult(
        val candidates: List<OnlineLyricCandidate>,
        val matched: OnlineLyricCandidate?,
        val failed: Boolean,
    )

    // ------------------------------------------------------------------
    // 用户动作：来源 / 偏移 / 播放控制
    // ------------------------------------------------------------------

    /** 手动重新搜索在线歌词（不清空当前已展示的歌词）。 */
    fun searchOnline(manual: Boolean = true) {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        val version = generation
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearching = true,
                searchError = null,
                isLoading = manual && it.parsed == null && !it.suppressed,
            )
        }
        searchJob = viewModelScope.launch {
            val pool = searchCandidatePool(key)
            if (!isCurrent(version)) return@launch
            updateIfCurrent(version) {
                it.copy(
                    isLoading = false,
                    isSearching = false,
                    candidates = pool.candidates,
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
        loadJob = viewModelScope.launch {
            try {
                val parsed = parseOnDefault(candidate.rawLyrics)
                if (parsed.lines.isEmpty()) {
                    updateIfCurrent(version) {
                        it.copy(isLoading = false, isSearching = false, message = "歌词为空或无法解析")
                    }
                    return@launch
                }
                if (!isCurrent(version)) return@launch
                val saved = withContext(Dispatchers.IO) {
                    lyricsRepository.save(
                        trackUid = uid,
                        rawLyrics = candidate.rawLyrics,
                        sourceType = LyricSourceType.ONLINE,
                        sourceName = candidate.sourceLabel(),
                        delayMs = delayMs,
                        isManual = true,
                    )
                }
                if (!isCurrent(version) || currentKey?.uid != uid) return@launch
                val local = saved.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
                if (local != null) {
                    sessionCandidates.put(uid, candidate)
                    onlinePreferences.edit().putBoolean(uid, true).apply()
                }
                Diag.log(TAG, "manual select uid=$uid source=${candidate.sourceLabel()}")
                updateIfCurrent(version) {
                    it.copy(
                        isLoading = false,
                        isSearching = false,
                        parsed = parsed,
                        rawText = candidate.rawLyrics,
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
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "select candidate failed", e)
                updateIfCurrent(version) {
                    it.copy(isLoading = false, isSearching = false, message = "歌词保存失败，请重试")
                }
            }
        }
    }

    /** 调整歌词偏移（毫秒，正数 = 歌词提前显示），立即生效并持久化。 */
    fun adjustOffset(deltaMs: Long) {
        val state = _uiState.value
        if (state.trackUid.isBlank()) return
        val newDelay = (state.delayMs + deltaMs).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        if (newDelay == state.delayMs) return
        applyOffset(newDelay)
    }

    /** 重置偏移为 0。 */
    fun resetOffset() {
        if (_uiState.value.delayMs == 0L) return
        applyOffset(0L)
    }

    private fun applyOffset(delayMs: Long) {
        val uid = _uiState.value.trackUid
        if (uid.isBlank()) return
        _uiState.update { it.copy(delayMs = delayMs) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { lyricsRepository.updateDelay(uid, delayMs) }
            }
        }
    }

    /** 点击歌词行跳转：歌词时间先减掉偏移，再换算成曲内播放进度。 */
    fun seekToLine(lineTimeMs: Long) {
        val delayMs = _uiState.value.delayMs
        val durationMs = playbackController.state.value.trackDurationMs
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

    /** 导入用户选择的本地歌词文件（content:// URI）。 */
    fun importLocal(uri: Uri) {
        val uid = currentKey?.uid?.takeIf { it.isNotBlank() } ?: return
        val delayMs = _uiState.value.delayMs
        viewModelScope.launch {
            try {
                val lyrics = readLocalLyricsFile(appContext.contentResolver, uri)
                onlinePreferences.edit().remove(uid).apply()
                sessionCandidates.remove(uid)
                lyricsRepository.save(uid, lyrics.raw, LyricSourceType.LOCAL_FILE, lyrics.name, delayMs, isManual = true)
                if (currentKey?.uid == uid) _uiState.update { it.copy(message = "已导入本地歌词") }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (currentKey?.uid == uid) _uiState.update { it.copy(message = error.message ?: "歌词导入失败") }
            }
        }
    }

    fun suppress() {
        val uid = _uiState.value.trackUid
        if (uid.isBlank()) return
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
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { lyricsRepository.suppress(uid) }
            }
        }
    }

    fun useLocal() = switchLocalSource(preferOnline = false)

    fun useOnline() = switchLocalSource(preferOnline = true)

    private fun switchLocalSource(preferOnline: Boolean) {
        val key = currentKey ?: return
        val state = _uiState.value
        if (state.localSourceName == null) return
        onlinePreferences.edit().putBoolean(key.uid, preferOnline).apply()
        Diag.log(TAG, "change lyric preference uid=${key.uid} online=$preferOnline")
        if (state.suppressed) restoreAuto() else loadTrack(key)
    }

    /** 恢复歌词时保留已导入的原文。 */
    fun restoreAuto() {
        val key = currentKey ?: return
        if (key.uid.isBlank()) return
        viewModelScope.launch {
            try {
                lyricsRepository.restore(key.uid)
                currentKey?.takeIf { it.uid == key.uid }?.let { loadTrack(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "restore lyrics failed", e)
                if (currentKey?.uid == key.uid) _uiState.update { it.copy(message = "恢复歌词失败，请重试") }
            }
        }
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

    private fun isCurrent(version: Long): Boolean = version == generation

    private fun updateIfCurrent(
        version: Long,
        transform: (LyricsUiState) -> LyricsUiState,
    ) {
        if (isCurrent(version)) _uiState.update(transform)
    }

    private suspend fun parseOnDefault(raw: String): ParsedLyrics =
        withContext(Dispatchers.Default) { LyricsParser.parse(raw) }

    private fun PlaybackState.toLyricsPlaybackState(): LyricsPlaybackState =
        LyricsPlaybackState(
            trackUid = currentTrack?.lyricsStorageKey().orEmpty(),
            isPlaying = isPlaying,
            isLoading = isLoading,
            positionMs = positionMs,
            trackDurationMs = trackDurationMs,
        )

    companion object {
        private const val TAG = "Lyrics"

        /** 偏移允许范围：±30s，避免误操作导致歌词完全错位。 */
        private const val MIN_OFFSET_MS = -30_000L
        private const val MAX_OFFSET_MS = 30_000L
    }
}

/** 歌词快照的稳定 key：优先 Track.uid，历史数据为空时退回专辑级稳定 key。 */
private fun com.wonderlandkid.biliaudio.data.model.Track.lyricsStorageKey(): String =
    uid.ifBlank { "album:$albumId" }

/** 来源面板/顶栏展示用的候选名称。 */
private fun OnlineLyricCandidate.sourceLabel(): String =
    buildString {
        if (artist.isNotBlank()) append("$artist - ")
        append(name)
        if (!LyricsMatcher.isLive(name) && LyricsMatcher.isLive(album)) append(" · $album")
    }
