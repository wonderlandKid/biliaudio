package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.repository.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.impl.SplitTextParser
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.data.model.ArchiveKind
import com.wonderlandkid.biliaudio.data.model.ArchiveTreeEntry
import com.wonderlandkid.biliaudio.data.model.ArchivePreview
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import com.wonderlandkid.biliaudio.ui.components.CoverPick

/** 导入页的入口；页面标题已说明「导入专辑」，分栏只保留入口名称。 */
enum class ImportTab(val label: String) {
    BV("BV 号"),

    /** 「归档」：专辑或音乐库 ZIP。 */
    SEARCH("搜索"),
    BATCH("归档"),
    LOCAL("本地"),
}

/**
 * 单个视频的「解析预览 → 编辑元信息 → 导入」状态。
 *
 * BV 和搜索各自保存一份草稿，复核页按入口读取。
 */
data class VideoImportState(
    /** 草稿身份：每次新建/重置草稿自增，异步预览响应只回填到发起时的同一草稿。 */
    val draftId: Long = 0L,
    /** 原始输入（BV 号 / 视频链接 / 搜索结果 bvid） */
    val input: String = "",
    val isParsing: Boolean = false,
    val info: BiliVideoInfo? = null,
    /** 可编辑的专辑名，解析成功后默认填视频标题；用户改过（含删空）后由草稿拥有 */
    val albumTitle: String = "",
    /** 可编辑的艺术家，解析成功后默认填 UP 主 */
    val artist: String = "",
    /** 用户是否手动编辑过对应字段（含手动删空）；编辑过则晚到的远端元信息不再覆盖 */
    val titleEdited: Boolean = false,
    val artistEdited: Boolean = false,
    /** 导入方式：整段单视频 / 多 P（每个 P 一首） */
    val importMode: ImportMode = ImportMode.SINGLE_VIDEO,
    val parseError: String? = null,
    val isImporting: Boolean = false,
    val importError: String? = null,
    /** 导入成功后的专辑 id（非空时展示成功卡片） */
    val importedAlbumId: Long? = null,
    val importedTitle: String? = null,
    val importedTrackCount: Int = 0,
    /** 可选的分曲文本（评论区歌名 + 时间点），实时解析成分割点 */
    val splitText: String = "",
    val splitEdited: Boolean = false,
    val fromChapters: Boolean = false,
    /** [SplitTextParser] 的解析结果；文本为空时为 null */
    val splitParse: SplitTextParser.Result? = null,
    /** 分曲文本的时间格式（手动指定可消除 1:03 这类歧义） */
    val splitTimeFormat: SplitTextParser.TimeFormat = SplitTextParser.TimeFormat.AUTO,
    /** 预览里选中、待导入成功后应用到专辑的封面（null = 用 B 站原始封面） */
    val pendingCover: CoverPick? = null,
) {
    /** 预览当前应展示的封面数据（优先待应用封面，否则 B 站封面） */
    val pendingCoverModel: Any?
        get() = when (val pick = pendingCover) {
            is CoverPick.Image -> pick.bytes
            CoverPick.RestoreBilibili -> null
            null -> info?.coverUrl
        }

    /** 解析出的分割点（可直接传给 AlbumImportRequest.segments；空文本 → 空列表 = 未分割专辑） */
    val splitSegments: List<SegmentSpec>
        get() = splitParse?.toSegmentSpecs().orEmpty()

    /** 文本非空但没识别出分割点时的错误提示（此时禁止导入） */
    val splitError: String?
        get() = if (importMode == ImportMode.MULTI_PAGE) {
            null
        } else if (splitText.isNotBlank() && splitSegments.isEmpty()) {
            "未识别到有效时间点：请检查分曲文本格式（如「00:42 歌名」/「歌名00:42」/「1.歌名00:42」），" +
                "或清空后以未分割专辑导入"
        } else {
            null
        }

    val canImport: Boolean
        get() = info != null && !isParsing && !isImporting &&
            importedAlbumId == null && splitError == null

    /** 多 P 自动分曲模式：每个分 P 自动成为一首，分曲文本不参与。 */
    val isMultiPageMode: Boolean
        get() = importMode == ImportMode.MULTI_PAGE && (info?.pages?.size ?: 0) > 1
}

/**
 * 「归档」Tab 状态。
 *
 * 流程：选择 ZIP → 选导入模式 → 解析预览（不写库，展示计划动作）
 * → 开始导入 → 逐条结果报告。
 */
data class ArchiveImportState(
    /** 导入模式，默认合并导入 */
    val mode: ArchiveImportMode = ArchiveImportMode.MERGE,
    val entries: List<ArchiveTreeEntry> = emptyList(),
    /** 从文件读取时的文件名（仅展示用） */
    val fileName: String? = null,
    val task: ArchiveTask? = null,
    /** 解析预览结果（不写库） */
    val preview: ArchivePreview? = null,
    val previewError: String? = null,
    val report: ArchiveImportReport? = null,
    val importError: String? = null,
) {
    val busy get() = task != null
    val canPreview get() = !busy && entries.isNotEmpty()
    val canImport get() = canPreview && preview != null && previewError == null
    val canReplace get() = canImport && mode == ArchiveImportMode.MERGE && preview?.kind == ArchiveKind.LIBRARY
}

enum class ArchiveTask { READ, PREVIEW, IMPORT }

data class LocalImportState(
    val busy: Boolean = false,
    val result: LocalAlbumImporter.FolderResult? = null,
    val error: String? = null,
)

data class ImportUiState(
    val selectedTab: ImportTab = ImportTab.BV,
    val local: LocalImportState = LocalImportState(),
    // ---- BV 号导入 ----
    val bv: VideoImportState = VideoImportState(),
    // ---- 归档 ----
    val archive: ArchiveImportState = ArchiveImportState(),
    // ---- 搜索导入 ----
    val searchQuery: String = "",
    val isSearching: Boolean = false,
    val searchResults: List<BiliVideoSearchItem> = emptyList(),
    val searchError: String? = null,
    /** 是否已经执行过搜索（用于区分「初始空态」与「无结果空态」） */
    val hasSearched: Boolean = false,
    /** 搜索结果预览（非空时弹出底部预览面板） */
    val searchPreview: VideoImportState? = null,
)

internal enum class ImportReviewSource { BV, SEARCH }

internal fun ImportUiState.draft(source: ImportReviewSource) = when (source) {
    ImportReviewSource.BV -> bv
    ImportReviewSource.SEARCH -> searchPreview
}

internal fun ImportUiState.updateDraft(
    source: ImportReviewSource,
    transform: (VideoImportState) -> VideoImportState,
): ImportUiState {
    val current = draft(source) ?: return this
    return when (source) {
        ImportReviewSource.BV -> copy(bv = transform(current))
        ImportReviewSource.SEARCH -> copy(searchPreview = transform(current))
    }
}
