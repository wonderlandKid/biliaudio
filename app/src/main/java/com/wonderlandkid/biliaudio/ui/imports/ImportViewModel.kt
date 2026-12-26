package com.wonderlandkid.biliaudio.ui.imports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.repository.LocalAlbumImporter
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
import com.wonderlandkid.biliaudio.ui.components.applyCoverSelection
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
 * - 归档 → [LibraryArchiveRepository.preview] 预览 → [LibraryArchiveRepository.importArchive]；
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
        runCatching { libraryArchiveRepository.sampleSegmentJson() }
            .getOrDefault("")
    }

    // ------------------------------------------------------------------
    // Tab
    // ------------------------------------------------------------------

    fun importLocalFolder(uri: android.net.Uri) {
        if (_uiState.value.local.busy) return
        _uiState.update { it.copy(local = LocalImportState(busy = true)) }
        viewModelScope.launch {
            try {
                val result = localAlbumImporter.importFolder(uri)
                _uiState.update { it.copy(local = LocalImportState(result = result)) }
            } catch (cancellation: CancellationException) {
                _uiState.update { it.copy(local = LocalImportState()) }
                throw cancellation
            } catch (error: Exception) {
                Diag.log("Import", "local album failed type=${error.javaClass.simpleName}")
                val message = localImportErrorMessage(error)
                _uiState.update { it.copy(local = LocalImportState(error = message ?: "本地专辑导入失败")) }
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

    internal fun updateTitle(source: ImportReviewSource, text: String) =
        updatePreviewDraft(source) { it.copy(albumTitle = text, titleEdited = true) }

    internal fun updateArtist(source: ImportReviewSource, text: String) =
        updatePreviewDraft(source) { it.copy(artist = text, artistEdited = true) }

    internal fun updateImportMode(source: ImportReviewSource, mode: ImportMode) =
        updatePreviewDraft(source) { it.copy(importMode = mode) }

    internal fun updateSplitTimeFormat(source: ImportReviewSource, format: SplitTextParser.TimeFormat) =
        updatePreviewDraft(source) { it.withSplitTimeFormat(format) }

    internal fun updateSplitText(source: ImportReviewSource, text: String) =
        updatePreviewDraft(source) { it.withSplitText(text) }

    internal fun updatePendingCover(source: ImportReviewSource, pick: CoverPick?) =
        updatePreviewDraft(source) { it.copy(pendingCover = pick) }

    /** 解析 BV 号 / 链接，成功后展示可编辑的预览卡片。 */
    fun parseBvInput() {
        val draft = _uiState.value.bv
        if (draft.isParsing || draft.isImporting) return
        val input = draft.input.trim()
        if (input.isEmpty()) {
            _uiState.update { it.copy(bv = it.bv.copy(parseError = "请输入 BV 号或视频链接")) }
            return
        }
        updatePreviewDraft(ImportReviewSource.BV) {
            it.copy(
                isParsing = true,
                parseError = null,
                importError = null,
                importedAlbumId = null,
                info = null,
            )
        }
        launchPreview(ImportReviewSource.BV, draft, input)
    }

    /** 清空 BV Tab 的输入与预览（成功卡片上的「再导入一个」）。 */
    fun resetBvImport() {
        bvPreviewJob?.cancel()
        val fresh = VideoImportState(draftId = bvPreviewRequests.newDraftId())
        _uiState.update { it.copy(bv = fresh) }
    }

    // ------------------------------------------------------------------
    // 归档
    // ------------------------------------------------------------------

    private val archive get() = _uiState.value.archive

    private fun setArchive(value: ArchiveImportState) {
        _uiState.update { it.copy(archive = value) }
    }

    fun setArchiveMode(mode: ArchiveImportMode) {
        if (mode != ArchiveImportMode.REPLACE && mode != archive.mode && !archive.busy) {
            setArchive(ArchiveImportState(mode, archive.text, archive.fileName))
        }
    }

    fun updateArchiveText(text: String) {
        if (!archive.busy) setArchive(ArchiveImportState(archive.mode, text))
    }

    fun clearArchive() = updateArchiveText("")

    fun loadArchiveFile(uri: Uri) {
        if (archive.busy) return
        val state = archive.copy(previewError = null, importError = null)
        runArchiveTask(state, ArchiveTask.READ) {
            val (fileName, text) = readArchiveTextFile(appContext, uri, MAX_ARCHIVE_FILE_BYTES)
            _messages.tryEmit("已读取文件：$fileName")
            ArchiveImportState(state.mode, text, fileName)
        }
    }

    fun previewArchive() {
        if (!archive.canPreview) return
        val state = ArchiveImportState(archive.mode, archive.text, archive.fileName)
        runArchiveTask(state, ArchiveTask.PREVIEW) {
            val preview = withContext(Dispatchers.IO) {
                libraryArchiveRepository.preview(state.text, state.mode)
            }
            state.copy(preview = preview)
        }
    }

    fun importArchive() {
        if (!archive.canImport) return
        val state = archive.copy(importError = null, report = null)
        runArchiveTask(state, ArchiveTask.IMPORT) {
            val report = withContext(Dispatchers.IO) {
                libraryArchiveRepository.importArchive(state.text, state.mode)
            }
            _messages.tryEmit(archiveReportSummary(report))
            state.copy(preview = null, report = report)
        }
    }

    // 整个任务沿用同一份输入，失败时保留可重试的预览。
    private fun runArchiveTask(
        state: ArchiveImportState,
        task: ArchiveTask,
        operation: suspend () -> ArchiveImportState,
    ) {
        setArchive(state.copy(task = task))
        viewModelScope.launch {
            val result = try {
                operation()
            } catch (ce: CancellationException) {
                setArchive(state)
                throw ce
            } catch (t: Throwable) {
                Diag.log("Import", "archive $task failed type=${t.javaClass.simpleName}")
                when (task) {
                    ArchiveTask.READ -> {
                        _messages.tryEmit("读取文件失败：${archiveFileReadError(t)}")
                        state
                    }
                    ArchiveTask.PREVIEW -> state.copy(previewError = archiveErrorMessage(t))
                    ArchiveTask.IMPORT -> state.copy(importError = archiveErrorMessage(t))
                }
            }
            setArchive(result)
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
        updatePreviewDraft(ImportReviewSource.SEARCH) {
            it.copy(isParsing = true, parseError = null, info = null, importedAlbumId = null)
        }
        launchPreview(ImportReviewSource.SEARCH, draft, draft.input)
    }

    fun dismissSearchPreview() {
        searchPreviewJob?.cancel()
        _uiState.update { it.copy(searchPreview = null) }
    }

    // ------------------------------------------------------------------
    // BV / 搜索草稿的共用异步流程
    // ------------------------------------------------------------------

    private fun previewTracker(slot: ImportReviewSource): PreviewRequestTracker = when (slot) {
        ImportReviewSource.BV -> bvPreviewRequests
        ImportReviewSource.SEARCH -> searchPreviewRequests
    }

    private fun updatePreviewDraft(slot: ImportReviewSource, transform: (VideoImportState) -> VideoImportState) {
        _uiState.update { it.updateDraft(slot, transform) }
    }

    private fun launchPreview(slot: ImportReviewSource, draft: VideoImportState, input: String) {
        val tracker = previewTracker(slot)
        val request = tracker.begin(draft.draftId)
        val job = viewModelScope.launch {
            try {
                val (info, chapters) = fetchVideoPreview(input)
                val current = _uiState.value.draft(slot)
                if (current != null && tracker.isCurrent(request, current)) {
                    if (current.titleEdited || current.artistEdited) {
                        Diag.log(
                            "Import",
                            "$slot keeps edited fields draft=${request.draftId}",
                        )
                    }
                    updatePreviewDraft(slot) { it.withPreviewInfo(info, chapters) }
                } else {
                    Diag.log("Import", "ignore stale $slot preview")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val current = _uiState.value.draft(slot)
                if (current != null && tracker.isCurrent(request, current)) {
                    updatePreviewDraft(slot) { it.withPreviewError(friendlyError(t)) }
                } else {
                    Diag.log("Import", "ignore stale $slot preview error")
                }
            }
        }
        when (slot) {
            ImportReviewSource.BV -> bvPreviewJob = job
            ImportReviewSource.SEARCH -> searchPreviewJob = job
        }
    }

    private suspend fun fetchVideoPreview(input: String): Pair<BiliVideoInfo, List<SegmentSpec>> {
        val info = withContext(Dispatchers.IO) { biliRepository.previewVideo(input) }
        return info to biliRepository.previewChapters(info)
    }

    internal fun importVideoDraft(slot: ImportReviewSource) {
        val state = _uiState.value.draft(slot) ?: return
        val info = state.info ?: return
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
                        _messages.tryEmit(result.successMessage())
                        // 封面应用失败不阻塞导入（专辑已创建成功）
                        val coverError = applyCoverSelection(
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
}
