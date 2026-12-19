package com.wonderlandkid.biliaudio.ui.imports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.impl.LibraryArchiveCodec
import com.wonderlandkid.biliaudio.data.impl.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.impl.SplitTextParser
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 导入页 ViewModel：
 * - BV 号 / 视频链接 → [BiliRepository.previewVideo] 解析预览 → [AlbumRepository.importAlbum]；
 * - 归档 / 批量文本 → [LibraryArchiveRepository.preview] 预览 → [LibraryArchiveRepository.importArchive]；
 * - 关键词搜索 → [BiliRepository.searchVideos] → 预览 → 导入。
 *
 * 依赖从 [com.wonderlandkid.biliaudio.di.AppContainer] 注入（通过 appViewModel {}）。
 */
class ImportViewModel(
    private val albumRepository: AlbumRepository,
    private val biliRepository: BiliRepository,
    private val libraryArchiveRepository: LibraryArchiveRepository,
    private val albumCoverRepository: AlbumCoverRepository,
    private val appContext: Context,
    private val localAlbumImporter: LocalAlbumImporter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()
    private var bvPreviewJob: Job? = null
    private var searchPreviewJob: Job? = null
    /** BV / 搜索草稿互不影响，各自维护草稿身份与请求序列。 */
    private val bvPreviewRequests = PreviewRequestTracker()
    private val searchPreviewRequests = PreviewRequestTracker()

    /** 一次性提示（Snackbar 用），避免把瞬时事件塞进持久状态。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /**
     * 最小分割点归档示例（由数据层 Codec 生成，保证与解析器完全一致）。
     * 供「支持的格式」卡片展示，懒加载避免无谓构造。
     */
    val sampleSegmentJson: String by lazy {
        runCatching { LibraryArchiveCodec().sampleSegmentJson() }
            .getOrDefault("")
    }

    // ------------------------------------------------------------------
    // Tab
    // ------------------------------------------------------------------

    fun importLocalFolder(uri: android.net.Uri) {
        if (_uiState.value.isImportingLocal) return
        _uiState.update { it.copy(isImportingLocal = true, localResult = null, localError = null) }
        viewModelScope.launch {
            try {
                val result = localAlbumImporter.importFolder(uri)
                _uiState.update { it.copy(localResult = result) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Diag.log("Import", "local album failed type=${error.javaClass.simpleName}")
                val message = localImportErrorMessage(error)
                _uiState.update { it.copy(localError = message ?: "本地专辑导入失败") }
            } finally {
                _uiState.update { it.copy(isImportingLocal = false) }
            }
        }
    }

    fun selectTab(tab: ImportTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    // ------------------------------------------------------------------
    // BV 号导入
    // ------------------------------------------------------------------

    fun updateBvInput(text: String) {
        if (_uiState.value.bv.input == text) return
        bvPreviewJob?.cancel()
        val fresh = VideoImportState(input = text, draftId = bvPreviewRequests.newDraftId())
        _uiState.update { it.copy(bv = fresh) }
    }

    fun openBvReview(): Boolean {
        val draft = _uiState.value.bv
        if (draft.input.isBlank()) return false
        if (draft.info == null && !draft.isParsing) parseBvInput()
        return true
    }

    fun updateBvAlbumTitle(text: String) {
        _uiState.update { it.copy(bv = it.bv.copy(albumTitle = text, titleEdited = true)) }
    }

    fun updateBvArtist(text: String) {
        _uiState.update { it.copy(bv = it.bv.copy(artist = text, artistEdited = true)) }
    }

    /** 切换整段/多 P 导入方式。 */
    fun updateBvImportMode(mode: ImportMode) {
        _uiState.update { it.copy(bv = it.bv.copy(importMode = mode)) }
    }

    /** 更新 BV 预览里的分曲文本，并实时解析成分割点。 */
    fun updateBvSplitTimeFormat(format: SplitTextParser.TimeFormat) {
        _uiState.update { it.copy(bv = it.bv.withSplitTimeFormat(format)) }
    }

    fun updateSearchPreviewSplitTimeFormat(format: SplitTextParser.TimeFormat) {
        updateSearchPreview { it.withSplitTimeFormat(format) }
    }

    fun updateBvSplitText(text: String) {
        _uiState.update { it.copy(bv = it.bv.withSplitText(text)) }
    }

    /** 更新 BV 预览里选中的待应用封面（null = 恢复使用 B 站封面）。 */
    fun updateBvPendingCover(pick: CoverPick?) {
        _uiState.update { it.copy(bv = it.bv.copy(pendingCover = pick)) }
    }

    /** 解析 BV 号 / 链接，成功后展示可编辑的预览卡片。 */
    fun parseBvInput() {
        val draft = _uiState.value.bv
        if (draft.isParsing || draft.isImporting) return
        val input = draft.input.trim()
        if (input.isEmpty()) {
            _uiState.update { it.copy(bv = it.bv.copy(parseError = "请输入 BV 号或视频链接")) }
            return
        }
        updatePreviewDraft(PreviewSlot.BV) {
            it.copy(
                isParsing = true,
                parseError = null,
                importError = null,
                importedAlbumId = null,
                info = null,
            )
        }
        launchPreview(PreviewSlot.BV, draft, input)
    }

    /** 把当前预览导入为一张专辑（SINGLE_VIDEO 模式）。 */
    fun importBv() {
        val state = _uiState.value.bv
        val info = state.info ?: return
        importVideoDraft(PreviewSlot.BV, state, info)
    }

    /** 清空 BV Tab 的输入与预览（成功卡片上的「再导入一个」）。 */
    fun resetBvImport() {
        bvPreviewJob?.cancel()
        val fresh = VideoImportState(draftId = bvPreviewRequests.newDraftId())
        _uiState.update { it.copy(bv = fresh) }
    }

    // ------------------------------------------------------------------
    // 归档 / 批量导入
    // ------------------------------------------------------------------

    /** 切换导入模式；模式影响预览的计划动作，因此清空旧预览与报告。 */
    fun setArchiveMode(mode: ArchiveImportMode) {
        if (mode == ArchiveImportMode.REPLACE) return
        _uiState.update { state ->
            if (state.archive.mode == mode) {
                state
            } else {
                state.copy(
                    archive = state.archive.copy(
                        mode = mode,
                        preview = null,
                        previewError = null,
                        report = null,
                        importError = null,
                    ),
                )
            }
        }
    }

    /** 文本变化：清空旧预览/报告/文件名（内容已与预览不对应）。 */
    fun updateArchiveText(text: String) {
        _uiState.update { state ->
            state.copy(
                archive = state.archive.copy(
                    text = text,
                    fileName = null,
                    preview = null,
                    previewError = null,
                    report = null,
                    importError = null,
                ),
            )
        }
    }

    /** 读取用户通过 OpenDocument 选择的归档文件（json/txt）。 */
    fun loadArchiveFile(uri: Uri) {
        _uiState.update {
            it.copy(
                archive = it.archive.copy(isReadingFile = true, previewError = null, importError = null),
            )
        }
        viewModelScope.launch {
            try {
                val (fileName, text) = readArchiveTextFile(appContext, uri, MAX_ARCHIVE_FILE_BYTES)
                _uiState.update {
                    it.copy(
                        archive = it.archive.copy(
                            isReadingFile = false,
                            fileName = fileName,
                            text = text,
                            preview = null,
                            previewError = null,
                            report = null,
                        ),
                    )
                }
                _messages.tryEmit("已读取文件：$fileName")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val reason = archiveFileReadError(t)
                _uiState.update { it.copy(archive = it.archive.copy(isReadingFile = false)) }
                _messages.tryEmit("读取文件失败：$reason")
            }
        }
    }

    /** 清空归档输入与结果（保留当前导入模式）。 */
    fun clearArchive() {
        _uiState.update {
            it.copy(archive = ArchiveImportState(mode = it.archive.mode))
        }
    }

    /** 解析归档文本并预览计划动作（不写库）。 */
    fun previewArchive() {
        val state = _uiState.value.archive
        val text = state.text
        if (text.isBlank()) {
            _uiState.update {
                it.copy(archive = it.archive.copy(previewError = "请先选择文件或粘贴内容"))
            }
            return
        }
        if (state.isPreviewing) return
        _uiState.update {
            it.copy(
                archive = it.archive.copy(
                    isPreviewing = true,
                    preview = null,
                    previewError = null,
                    report = null,
                    importError = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    libraryArchiveRepository.preview(text, state.mode)
                }
                _uiState.update {
                    it.copy(archive = it.archive.copy(isPreviewing = false, preview = preview))
                }
                if (preview.parseErrors.isNotEmpty()) {
                    _messages.tryEmit("预览完成：${preview.parseErrors.size} 条条目解析失败，详见下方列表")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        archive = it.archive.copy(
                            isPreviewing = false,
                            previewError = archiveErrorMessage(t),
                        ),
                    )
                }
            }
        }
    }

    /** 按当前模式执行分享文件导入。 */
    fun importArchive() {
        val state = _uiState.value.archive
        if (state.text.isBlank()) {
            _uiState.update {
                it.copy(archive = it.archive.copy(importError = "请先选择文件或粘贴内容"))
            }
            return
        }
        if (state.preview == null) {
            _uiState.update {
                it.copy(archive = it.archive.copy(importError = "请先解析预览，确认导入计划后再开始导入"))
            }
            return
        }
        if (state.isImporting) return
        _uiState.update {
            it.copy(archive = it.archive.copy(isImporting = true, importError = null, report = null))
        }
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    libraryArchiveRepository.importArchive(state.text, state.mode)
                }
                // 预览的计划动作已执行完毕，清空避免与报告混淆
                _uiState.update {
                    it.copy(
                        archive = it.archive.copy(
                            isImporting = false,
                            report = report,
                            preview = null,
                            previewError = null,
                        ),
                    )
                }
                _messages.tryEmit(archiveReportSummary(report))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        archive = it.archive.copy(
                            isImporting = false,
                            importError = archiveErrorMessage(t),
                        ),
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 搜索导入
    // ------------------------------------------------------------------

    fun updateSearchQuery(text: String) {
        _uiState.update { it.copy(searchQuery = text, searchError = null) }
    }

    fun search() {
        val keyword = _uiState.value.searchQuery.trim()
        if (keyword.isEmpty()) {
            _messages.tryEmit("请输入搜索关键词")
            return
        }
        if (_uiState.value.isSearching) return
        _uiState.update {
            it.copy(isSearching = true, searchError = null, hasSearched = true, searchResults = emptyList())
        }
        viewModelScope.launch {
            try {
                val results = withContext(Dispatchers.IO) { biliRepository.searchVideos(keyword) }
                _uiState.update { it.copy(isSearching = false, searchResults = results) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isSearching = false, searchError = friendlyError(t))
                }
            }
        }
    }

    fun openSearchPreview(item: BiliVideoSearchItem) {
        if (_uiState.value.searchPreview?.input == item.bvid) return
        searchPreviewJob?.cancel()
        val fresh = VideoImportState(input = item.bvid, draftId = searchPreviewRequests.newDraftId())
        _uiState.update { it.copy(searchPreview = fresh) }
        retrySearchPreview()
    }

    fun retrySearchPreview() {
        val draft = _uiState.value.searchPreview ?: return
        if (draft.isParsing || draft.isImporting) return
        updatePreviewDraft(PreviewSlot.SEARCH) {
            it.copy(isParsing = true, parseError = null, info = null, importedAlbumId = null)
        }
        launchPreview(PreviewSlot.SEARCH, draft, draft.input)
    }

    fun updateSearchPreviewTitle(text: String) {
        updateSearchPreview { it.copy(albumTitle = text, titleEdited = true) }
    }

    fun updateSearchPreviewArtist(text: String) {
        updateSearchPreview { it.copy(artist = text, artistEdited = true) }
    }

    fun updateSearchPreviewImportMode(mode: ImportMode) {
        updateSearchPreview { it.copy(importMode = mode) }
    }

    /** 更新搜索预览里的分曲文本，并实时解析成分割点。 */
    fun updateSearchPreviewSplitText(text: String) {
        updateSearchPreview { it.withSplitText(text) }
    }

    /** 更新搜索预览里选中的待应用封面（null = 恢复使用 B 站封面）。 */
    fun updateSearchPreviewPendingCover(pick: CoverPick?) {
        updateSearchPreview { it.copy(pendingCover = pick) }
    }

    fun importSearchPreview() {
        val state = _uiState.value.searchPreview ?: return
        val info = state.info ?: return
        importVideoDraft(PreviewSlot.SEARCH, state, info)
    }

    fun dismissSearchPreview() {
        searchPreviewJob?.cancel()
        _uiState.update { it.copy(searchPreview = null) }
    }

    // ------------------------------------------------------------------
    // BV / 搜索草稿的共用异步流程
    // ------------------------------------------------------------------

    private enum class PreviewSlot(
        val editedLogPrefix: String,
        val staleLogLabel: String,
    ) {
        BV(editedLogPrefix = "preview", staleLogLabel = "bv preview"),
        SEARCH(editedLogPrefix = "search preview", staleLogLabel = "search preview"),
    }

    private fun previewTracker(slot: PreviewSlot): PreviewRequestTracker = when (slot) {
        PreviewSlot.BV -> bvPreviewRequests
        PreviewSlot.SEARCH -> searchPreviewRequests
    }

    private fun readPreviewDraft(slot: PreviewSlot): VideoImportState? = when (slot) {
        PreviewSlot.BV -> _uiState.value.bv
        PreviewSlot.SEARCH -> _uiState.value.searchPreview
    }

    private fun updatePreviewDraft(
        slot: PreviewSlot,
        transform: (VideoImportState) -> VideoImportState,
    ) {
        when (slot) {
            PreviewSlot.BV -> _uiState.update { it.copy(bv = transform(it.bv)) }
            PreviewSlot.SEARCH -> updateSearchPreview(transform)
        }
    }

    private fun launchPreview(slot: PreviewSlot, draft: VideoImportState, input: String) {
        val tracker = previewTracker(slot)
        val request = tracker.begin(draft.draftId)
        val job = viewModelScope.launch {
            try {
                val (info, chapters) = fetchVideoPreview(input)
                val current = readPreviewDraft(slot)
                if (current != null && tracker.isCurrent(request, current)) {
                    if (current.titleEdited || current.artistEdited) {
                        Diag.log(
                            "Import",
                            "${slot.editedLogPrefix} keeps edited fields draft=${request.draftId}",
                        )
                    }
                    updatePreviewDraft(slot) { it.withPreviewInfo(info, chapters) }
                } else {
                    Diag.log("Import", "ignore stale ${slot.staleLogLabel}")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val current = readPreviewDraft(slot)
                if (current != null && tracker.isCurrent(request, current)) {
                    updatePreviewDraft(slot) { it.withPreviewError(friendlyError(t)) }
                } else {
                    Diag.log("Import", "ignore stale ${slot.staleLogLabel} error")
                }
            }
        }
        when (slot) {
            PreviewSlot.BV -> bvPreviewJob = job
            PreviewSlot.SEARCH -> searchPreviewJob = job
        }
    }

    private suspend fun fetchVideoPreview(input: String): Pair<BiliVideoInfo, List<SegmentSpec>> {
        val info = withContext(Dispatchers.IO) { biliRepository.previewVideo(input) }
        return info to biliRepository.previewChapters(info)
    }

    private fun importVideoDraft(slot: PreviewSlot, state: VideoImportState, info: BiliVideoInfo) {
        val pendingCover = state.pendingCover
        // 分曲文本非空但识别 0 个分割点：禁止导入并提示
        state.splitError?.let { message ->
            updatePreviewDraft(slot) { it.copy(importError = message) }
            _messages.tryEmit(message)
            return
        }
        if (state.isImporting) return
        updatePreviewDraft(slot) { it.copy(isImporting = true, importError = null) }
        viewModelScope.launch {
            try {
                // 防御性切 IO：即使实现层未自行切线程，也不会阻塞主线程
                val result = withContext(Dispatchers.IO) {
                    albumRepository.importAlbum(buildAlbumImportRequest(state, info))
                }
                when (result) {
                    is ImportResult.Success -> {
                        updatePreviewDraft(slot) {
                            it.copy(
                                isImporting = false,
                                importedAlbumId = result.albumId,
                                importedTitle = result.albumTitle,
                                importedTrackCount = result.trackCount,
                                // 封面已在上方记录，成功态清空待应用封面
                                pendingCover = null,
                            )
                        }
                        _messages.tryEmit(importSuccessMessage(result.albumTitle, result.trackCount))
                        // 封面应用失败不阻塞导入（专辑已创建成功）
                        val coverError = applyPendingCover(
                            albumId = result.albumId,
                            pick = pendingCover,
                            albumCoverRepository = albumCoverRepository,
                            albumRepository = albumRepository,
                        )
                        if (coverError != null) _messages.tryEmit(coverError)
                    }

                    is ImportResult.Failure -> {
                        updatePreviewDraft(slot) {
                            it.copy(isImporting = false, importError = result.message)
                        }
                        _messages.tryEmit(result.message)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                updatePreviewDraft(slot) { it.copy(isImporting = false, importError = friendlyError(t)) }
            }
        }
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private fun updateSearchPreview(transform: (VideoImportState) -> VideoImportState) {
        _uiState.update { state ->
            val current = state.searchPreview ?: return@update state
            state.copy(searchPreview = transform(current))
        }
    }
}
