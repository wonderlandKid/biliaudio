package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.impl.SplitTextParser
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.data.model.SegmentSpec

/**
 * 一次预览请求的身份。响应只有在「草稿仍然是发起时的草稿」且「没有更新的请求」时才允许回填，
 * 避免切换 BV / 刷新预览后旧响应覆盖当前草稿。
 */
internal data class PreviewRequest(val draftId: Long, val requestId: Long)

/** 为 BV / 搜索各持有一份的预览请求序列（纯状态，便于单测乱序回填）。 */
internal class PreviewRequestTracker {
    private var nextDraftId = 0L
    private var latestRequestId = 0L

    fun newDraftId(): Long = ++nextDraftId

    fun begin(draftId: Long): PreviewRequest = PreviewRequest(draftId, ++latestRequestId)

    fun isCurrent(request: PreviewRequest, draft: VideoImportState): Boolean =
        request.requestId == latestRequestId && request.draftId == draft.draftId
}

/** 预览成功：远端标题/艺术家只初始化当前草稿中用户没编辑过的字段。 */
internal fun VideoImportState.withPreviewInfo(
    info: BiliVideoInfo,
    chapters: List<SegmentSpec> = emptyList(),
): VideoImportState = copy(
    isParsing = false,
    info = info,
    albumTitle = if (titleEdited) albumTitle else info.title,
    artist = if (artistEdited) artist else info.ownerName,
    importMode = if (info.pages.size > 1) ImportMode.MULTI_PAGE else ImportMode.SINGLE_VIDEO,
).let { preview ->
    if (splitEdited || splitText.isNotEmpty() || info.pages.size != 1 || chapters.isEmpty()) return@let preview
    val text = chapters.joinToString("\n") {
        val seconds = it.startMs / 1000
        "%02d:%02d:%02d %s".format(java.util.Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60, it.title)
    }
    val parsed = SplitTextParser.parse(text, splitTimeFormat)
    if (parsed.toSegmentSpecs() != chapters) preview
    else preview.copy(splitText = text, splitParse = parsed, fromChapters = true)
}

internal fun VideoImportState.withPreviewError(message: String): VideoImportState =
    copy(isParsing = false, parseError = message)

/** 更新分曲文本并重新解析（解析是纯文本操作，很快，直接主线程）。 */
internal fun VideoImportState.withSplitText(text: String): VideoImportState = copy(
    splitText = text,
    splitEdited = true,
    fromChapters = false,
    splitParse = if (text.isBlank()) null else SplitTextParser.parse(text, splitTimeFormat),
)

internal fun VideoImportState.withSplitTimeFormat(format: SplitTextParser.TimeFormat): VideoImportState = copy(
    splitTimeFormat = format,
    splitParse = if (splitText.isBlank()) null else SplitTextParser.parse(splitText, format),
)

internal fun buildAlbumImportRequest(state: VideoImportState, info: BiliVideoInfo): AlbumImportRequest =
    AlbumImportRequest(
        bvidOrUrl = info.bvid,
        albumTitle = state.albumTitle.trim().ifBlank { null },
        artist = state.artist.trim().ifBlank { null },
        mode = state.importMode,
        // 多 P 模式不使用分曲文本；单视频模式空文本 → 未分割专辑
        segments = if (state.importMode == ImportMode.MULTI_PAGE) emptyList() else state.splitSegments,
    )
