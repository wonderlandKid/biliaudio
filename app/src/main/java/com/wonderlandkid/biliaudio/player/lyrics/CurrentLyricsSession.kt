package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.lyrics.LyricsSourcePreferences
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import com.wonderlandkid.biliaudio.player.LatestTask
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
 * 进程级当前曲歌词会话。
 *
 * - 单飞加载：只有这里读仓库/在线匹配/写库，页面和桌面消费者共享 [uiState]；
 * - 按需激活：[acquire] 的消费者为 0 时停止跟踪播放与加载，本地歌词变更只记脏、不搜索；
 *   状态保留，最后一个消费者退出后仍可读取，重新激活时再补加载；
 * - 迟到校验：切歌时取消加载和搜索，发布前检查所属任务。用户写入另按曲目键保存。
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
    private val loading = LatestTask(scope)
    private val searching = LatestTask(scope)
    private var currentKey: LyricsTrackKey? = null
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
                load(key, keepMessage = true)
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
                synchronized(lock) {
                    if (closed) return
                    closed = true
                    release()
                }
            }
        }
    }

    private fun hasConsumers(): Boolean = synchronized(lock) { consumers > 0 }

    private fun release() {
        if (consumers == 0) return
        consumers--
        if (consumers > 0) return
        trackingJob?.cancel()
        trackingJob = null
        val state = _uiState.value
        if (state.isLoading || state.isSearching || loading.isActive || searching.isActive) {
            needsReload = true
        }
        cancelRequests()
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
        if (!needsReload && key == currentKey) return
        load(key)
    }

    private fun clearTrack(key: LyricsTrackKey) {
        beginTrack(key)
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
        beginTrack(key)
        _uiState.value = LyricsUiState(
            trackUid = key.uid,
            trackId = key.trackId,
            title = key.title,
            artist = key.artist,
            isLoading = true,
            message = _uiState.value.message.takeIf { keepMessage },
        )
        loading.launch {
            try {
                resolveLyrics(key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "load lyrics failed: ${e.javaClass.simpleName}: ${e.message}", e)
                publish {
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
    private suspend fun readStored(key: LyricsTrackKey): Pair<StoredLyrics, String>? = withContext(ioDispatcher) {
        lyricsRepository.getStored(key.uid)?.let { return@withContext it to key.uid }
        val legacy = key.legacyUid ?: return@withContext null
        lyricsRepository.getStored(legacy)?.takeIf(::isReusableLegacyStored)?.let { it to legacy }
    }

    private suspend fun resolveLyrics(key: LyricsTrackKey) {
        val entry = readStored(key)
        currentCoroutineContext().ensureActive()
        activeStoredUid = entry?.second
        val stored = entry?.first
        val local = stored?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
        // 旧 album 偏好只服务于「当前读到的就是旧共享行」；
        // 本曲自己的本地行（例如批量导入）不能继承旧专辑的在线优先值。
        val prefersOnline = resolvePrefersOnline(
            stored = stored,
            legacyUid = key.legacyUid,
            activeStoredUid = activeStoredUid,
            ownPreference = sourcePreferences.preference(key.uid),
            preference = sourcePreferences::preference,
        )
        publish {
            it.copy(localSourceName = local?.sourceName, prefersOnline = prefersOnline, delayMs = stored?.delayMs ?: 0L)
        }

        if (stored?.suppressed == true) return publish { it.withStored(stored, parsed = null) }
        if (prefersOnline) {
            if (restoreSessionCandidate(key.uid)) return
        } else if (stored != null && stored.rawLyrics.isNotBlank() && !key.isOutdatedLiveStored(stored)) {
            val parsed = parseForDisplay(stored.rawLyrics)
            if (!parsed.isEmpty) return publish { it.withStored(stored, parsed) }
            Diag.log(TAG, "stored lyrics parse empty uid=${key.uid}, will search online")
        }
        publish { it.copy(isSearching = true) }
        searchAndApplyAuto(key)
    }

    private suspend fun restoreSessionCandidate(uid: String): Boolean {
        val candidate = sessionCandidates[uid] ?: return false
        val parsed = parseForDisplay(candidate.rawLyrics)
        if (parsed.isEmpty) {
            sessionCandidates.remove(uid)
            return false
        }
        publish {
            it.withOnline(candidate, parsed, manual = true).copy(
                candidates = listOf(candidate),
                candidateFormats = mapOf(candidate.id to parsed.formatLabel()),
            )
        }
        return true
    }

    private fun LyricsUiState.withStored(stored: StoredLyrics, parsed: ParsedLyrics?) = copy(
        isLoading = false,
        parsed = parsed,
        rawText = if (stored.suppressed) "" else stored.rawLyrics,
        selectedCandidateId = if (!stored.suppressed && stored.sourceType == LyricSourceType.ONLINE)
            sourcePreferences.candidateId(trackUid) else null,
        sourceType = stored.sourceType,
        sourceName = stored.sourceName,
        isManual = stored.isManual,
        suppressed = stored.suppressed,
        errorMessage = null,
    )

    private suspend fun searchAndApplyAuto(key: LyricsTrackKey) {
        val pool = searchCandidatePool(key)
        currentCoroutineContext().ensureActive()
        val preferred = if (_uiState.value.prefersOnline) sourcePreferences.candidateId(key.uid) else null
        val restored = pool.candidates.firstOrNull { it.id == preferred }
        val matched = restored ?: pool.matched
        val parsed = matched?.let { parseForDisplay(it.rawLyrics) }
        if (matched == null || parsed == null || parsed.isEmpty) {
            publish {
                val result = it.withSearchResults(pool)
                val reason = if (pool.candidates.isEmpty()) "暂无歌词" else "没有匹配到合适的歌词"
                result.copy(errorMessage = result.searchError ?: reason)
            }
            return
        }

        currentCoroutineContext().ensureActive()
        val delayMs = _uiState.value.delayMs
        val saved = ioOrNull {
            lyricsRepository.save(
                key.uid, matched.rawLyrics, LyricSourceType.ONLINE, matched.sourceLabel(),
                delayMs = delayMs, isManual = false,
            )
        }
        currentCoroutineContext().ensureActive()
        if (saved != null) activeStoredUid = key.uid
        if (saved?.sourceType == LyricSourceType.ONLINE && saved.rawLyrics == matched.rawLyrics) {
            sourcePreferences.setCandidateId(key.uid, matched.id)
        }
        Diag.log(TAG, "auto matched uid=${key.uid} source=${matched.sourceLabel()}")
        publish {
            it.withSearchResults(pool).withOnline(matched, parsed, manual = restored != null)
                .copy(delayMs = saved?.delayMs ?: it.delayMs)
        }
    }

    private suspend fun searchCandidatePool(key: LyricsTrackKey): CandidatePoolResult {
        val selectedId = _uiState.value.existingCandidateId { sourcePreferences.candidateId(key.uid) }
        return withContext(ioDispatcher) { LyricsSearch(lyricsRepository, key).run(selectedId) }
    }

    // ------------------------------------------------------------------
    // 用户动作：来源 / 偏移 / 播放控制
    // ------------------------------------------------------------------

    /** 手动重新搜索在线歌词（不清空当前已展示的歌词）。 */
    fun searchOnline(manual: Boolean = true) {
        val key = activeKey() ?: return
        _uiState.update {
            it.copy(
                isSearching = true,
                searchError = null,
                isLoading = manual && it.parsed == null && !it.suppressed,
            )
        }
        searching.launch {
            try {
                val pool = searchCandidatePool(key)
                publish { it.withSearchResults(pool) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "manual search failed uid=${key.uid}: ${e.javaClass.simpleName}: ${e.message}", e)
                publish {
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
        val key = activeKey() ?: return
        val uid = key.uid
        val delayMs = _uiState.value.delayMs
        searching.cancel()
        loading.launch {
            try {
                val parsed = parseForDisplay(candidate.rawLyrics)
                if (parsed.lines.isEmpty()) {
                    publish {
                        it.copy(isLoading = false, isSearching = false, message = "歌词为空或无法解析")
                    }
                    return@launch
                }
                ensureActive()

                // 当前读的是旧共享本地行时，先把本地原文复制到本曲 own key，
                // 再记录在线偏好/候选；绝不 resume 旧共享行，避免解除其他曲目的关闭状态。
                val activeUid = activeStoredUid
                val sharedLocal = activeUid
                    ?.takeIf { it != uid }
                    ?.let { storageUid -> withContext(ioDispatcher) { lyricsRepository.getStored(storageUid) } }
                    ?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE && it.rawLyrics.isNotBlank() }

                if (sharedLocal != null) skipNextLocalUpdateUid = uid
                val saveRaw = sharedLocal?.rawLyrics ?: candidate.rawLyrics
                val saveSource = if (sharedLocal != null) LyricSourceType.LOCAL_FILE else LyricSourceType.ONLINE
                val saveName = sharedLocal?.sourceName ?: candidate.sourceLabel()
                val saveDelay = sharedLocal?.delayMs ?: delayMs
                val saved = withContext(ioDispatcher) {
                    lyricsRepository.save(
                        trackUid = uid,
                        rawLyrics = saveRaw,
                        sourceType = saveSource,
                        sourceName = saveName,
                        delayMs = saveDelay,
                        isManual = true,
                    )
                }
                ensureActive()
                activeStoredUid = uid
                val local = saved.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
                if (local != null) {
                    sessionCandidates[uid] = candidate
                    sourcePreferences.setPrefersOnline(uid, true)
                }
                sourcePreferences.setCandidateId(uid, candidate.id)
                Diag.log(TAG, "manual select uid=$uid source=${candidate.sourceLabel()}")
                publish {
                    it.withOnline(candidate, parsed, manual = true).copy(
                        localSourceName = local?.sourceName,
                        prefersOnline = local != null,
                        delayMs = saved.delayMs,
                        message = "已切换歌词来源",
                    )
                }
            } catch (e: Exception) {
                skipNextLocalUpdateUid = null
                if (e is CancellationException) throw e
                Diag.log(TAG, "select candidate failed", e)
                publish {
                    it.copy(isLoading = false, isSearching = false, message = "歌词保存失败，请重试")
                }
            }
        }
    }

    /** 调整歌词偏移（毫秒，正数 = 歌词提前显示），立即生效并持久化。 */
    fun adjustOffset(deltaMs: Long) {
        applyOffset((_uiState.value.delayMs + deltaMs).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS))
    }

    fun resetOffset() = applyOffset(0L)

    private fun applyOffset(delayMs: Long) {
        val state = _uiState.value
        val key = activeKey(state) ?: return
        if (state.delayMs == delayMs) return
        val storageUid = activeStoredUid ?: key.uid
        _uiState.update { it.copy(delayMs = delayMs) }
        scope.launch {
            ioOrNull { lyricsRepository.updateDelay(storageUid, delayMs) }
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

    // ------------------------------------------------------------------
    // 本地歌词 / 关闭 / 恢复
    // ------------------------------------------------------------------

    /** 发起导入时绑定当前曲；返回 null 表示没有可导入的曲目。 */
    fun beginLocalImport(): LyricsImportTarget? {
        val state = _uiState.value
        val key = activeKey(state) ?: return null
        return LyricsImportTarget(key, state.delayMs)
    }

    /**
     * 保存已由页面读入并校验过的本地歌词文件；本地更新流会触发一次重载。
     * 文件选择/读取期间已切歌时取消并提示，绝不写到下一首的键或偏移上。
     */
    fun importLocal(target: LyricsImportTarget, raw: String, name: String) {
        val key = target.key
        if (activeKey() != key) {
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
        val key = activeKey() ?: return
        cancelRequests()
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
            ioOrNull { lyricsRepository.suppress(storageUid) }
        }
    }

    fun useLocal() = switchLocalSource(preferOnline = false)

    fun useOnline() = switchLocalSource(preferOnline = true)

    private fun switchLocalSource(preferOnline: Boolean) {
        val state = _uiState.value
        val key = activeKey(state) ?: return
        if (state.localSourceName == null) return
        sourcePreferences.setPrefersOnline(key.uid, preferOnline)
        Diag.log(TAG, "change lyric preference uid=${key.uid} online=$preferOnline")
        if (state.suppressed) restoreAuto() else load(key)
    }

    /** 恢复歌词时保留已导入的原文。 */
    fun restoreAuto() {
        val key = activeKey() ?: return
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

    private fun activeKey(state: LyricsUiState = _uiState.value): LyricsTrackKey? =
        currentKey?.takeIf { it.uid.isNotBlank() && it.trackId == state.trackId && it.uid == state.trackUid }

    private fun cancelRequests() {
        loading.cancel()
        searching.cancel()
    }

    private fun beginTrack(key: LyricsTrackKey) {
        cancelRequests()
        currentKey = key
        needsReload = false
        activeStoredUid = null
    }

    private suspend fun publish(transform: (LyricsUiState) -> LyricsUiState) {
        currentCoroutineContext().ensureActive()
        _uiState.update(transform)
    }

    private suspend fun <T> ioOrNull(block: suspend () -> T): T? =
        withContext(ioDispatcher) {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Diag.log(TAG, "lyrics write failed: ${error.javaClass.simpleName}")
                null
            }
        }

    /** 同一份原文只解析一次；进度 tick 不触发解析。 */
    private suspend fun parseForDisplay(raw: String): ParsedLyrics {
        val cached = cachedParsed
        if (cached != null && cachedRaw == raw) return cached
        val parsed = withContext(ioDispatcher) { LyricsParser.parse(raw) }
        cachedRaw = raw
        cachedParsed = parsed
        return parsed
    }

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
