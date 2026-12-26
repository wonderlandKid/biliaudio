package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.model.ArchiveKind
import com.wonderlandkid.biliaudio.data.model.ArchivePreview
import com.wonderlandkid.biliaudio.data.model.BiliPage
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.data.net.BiliJson
import com.wonderlandkid.biliaudio.data.net.ChapterResponse
import com.wonderlandkid.biliaudio.data.net.segments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导入预览草稿的归属规则（CP1）：
 * - 远端标题/艺术家只初始化用户没编辑过的字段，手动删空视为编辑过；
 * - 异步预览响应只在草稿身份与请求序号都未过期时回填，切换/刷新后旧响应被丢弃。
 */
class ImportDraftOwnershipTest {

    @Test
    fun archiveTasksExcludeEachOtherAndRequirePreviewBeforeWriting() {
        val draft = ArchiveImportState(entries = com.wonderlandkid.biliaudio.data.model.ArchiveZip.album("{}"))
        assertTrue(draft.canPreview)
        assertFalse(draft.canImport)
        val ready = draft.copy(preview = ArchivePreview(ArchiveKind.ALBUM, 1, 2, emptyList()))
        assertTrue(ready.canImport)
        assertFalse(ready.canReplace)
        val library = ready.copy(preview = ArchivePreview(ArchiveKind.LIBRARY, 1, 2, emptyList()))
        assertTrue(library.canReplace)
        assertFalse(library.copy(task = ArchiveTask.IMPORT).canReplace)
        assertFalse(ready.copy(previewError = "失败").canImport)
        for (task in ArchiveTask.entries) {
            val active = ready.copy(task = task)
            assertFalse(active.canPreview)
            assertFalse(active.canImport)
        }
    }

    @Test
    fun editsStayWithTheirSourceAndCannotRecreateADismissedPreview() {
        val initial = ImportUiState(searchPreview = VideoImportState())
        val edited = initial.updateDraft(ImportReviewSource.SEARCH) { it.copy(artist = "搜索") }
            .updateDraft(ImportReviewSource.BV) { it.copy(artist = "链接") }
        assertEquals("搜索", edited.draft(ImportReviewSource.SEARCH)?.artist)
        assertEquals("链接", edited.draft(ImportReviewSource.BV)?.artist)
        val closed = edited.copy(searchPreview = null)
        assertEquals(closed, closed.updateDraft(ImportReviewSource.SEARCH) { error("已关闭") })
    }

    private fun info(
        title: String = "【官方 MV】Never Gonna Give You Up - Rick Astley",
        ownerName: String = "索尼音乐中国",
        pageCount: Int = 1,
    ) = BiliVideoInfo(
        bvid = "BV1GJ411x7h7",
        aid = 1L,
        title = title,
        coverUrl = "https://example.invalid/cover.jpg",
        durationMs = 213_000L,
        ownerName = ownerName,
        pages = (1..pageCount).map { page ->
            BiliPage(page = page, cid = page.toLong(), title = "P$page", durationMs = 213_000L)
        },
    )

    @Test
    fun `未编辑的草稿用远端标题和艺术家初始化`() {
        val draft = VideoImportState(input = "BV1GJ411x7h7", draftId = 1L, isParsing = true)

        val applied = draft.withPreviewInfo(info())

        assertEquals("【官方 MV】Never Gonna Give You Up - Rick Astley", applied.albumTitle)
        assertEquals("索尼音乐中国", applied.artist)
        assertFalse(applied.isParsing)
        assertEquals(ImportMode.SINGLE_VIDEO, applied.importMode)
    }

    @Test
    fun `编辑过标题后晚到的远端标题不覆盖草稿`() {
        val draft = VideoImportState(
            input = "BV1GJ411x7h7",
            draftId = 1L,
            isParsing = true,
            albumTitle = "Never Gonna Give You Up",
            titleEdited = true,
        )

        val applied = draft.withPreviewInfo(info())

        assertEquals("Never Gonna Give You Up", applied.albumTitle)
        // 没编辑过的兄弟字段仍由远端初始化
        assertEquals("索尼音乐中国", applied.artist)
    }

    @Test
    fun `手动删空标题同样由草稿拥有`() {
        val draft = VideoImportState(
            input = "BV1GJ411x7h7",
            draftId = 1L,
            isParsing = true,
            albumTitle = "",
            titleEdited = true,
        )

        assertEquals("", draft.withPreviewInfo(info()).albumTitle)
    }

    @Test
    fun `编辑过艺术家后远端艺术家不覆盖`() {
        val draft = VideoImportState(
            input = "BV1GJ411x7h7",
            draftId = 1L,
            isParsing = true,
            artist = "自填艺术家",
            artistEdited = true,
        )

        val applied = draft.withPreviewInfo(info())

        assertEquals("自填艺术家", applied.artist)
        assertEquals("【官方 MV】Never Gonna Give You Up - Rick Astley", applied.albumTitle)
    }

    @Test
    fun `多 P 视频预览后按分 P 模式导入`() {
        val draft = VideoImportState(input = "BV1sp4y1B7bH", draftId = 1L, isParsing = true)

        assertEquals(ImportMode.MULTI_PAGE, draft.withPreviewInfo(info(pageCount = 13)).importMode)
    }

    @Test
    fun `预览失败结束解析并保留草稿文本`() {
        val draft = VideoImportState(
            input = "BV1GJ411x7h7",
            draftId = 1L,
            isParsing = true,
            albumTitle = "半成品标题",
            titleEdited = true,
        )

        val failed = draft.withPreviewError("网络连接失败")

        assertEquals(false, failed.isParsing)
        assertEquals("半成品标题", failed.albumTitle)
        assertEquals("网络连接失败", failed.parseError)
    }

    @Test
    fun `同草稿的新请求会让旧响应过期`() {
        val tracker = PreviewRequestTracker()
        val draftId = tracker.newDraftId()
        val first = tracker.begin(draftId)
        val second = tracker.begin(draftId)
        val draft = VideoImportState(input = "BV1GJ411x7h7", draftId = draftId)

        assertFalse(tracker.isCurrent(first, draft))
        assertTrue(tracker.isCurrent(second, draft))
    }

    @Test
    fun `切换 BV 后旧请求不再回填新草稿`() {
        val tracker = PreviewRequestTracker()
        val oldDraftId = tracker.newDraftId()
        val oldRequest = tracker.begin(oldDraftId)
        val newDraftId = tracker.newDraftId()
        val newDraft = VideoImportState(input = "BV1sp4y1B7bH", draftId = newDraftId)

        assertFalse(tracker.isCurrent(oldRequest, newDraft))

        val newRequest = tracker.begin(newDraftId)
        assertTrue(tracker.isCurrent(newRequest, newDraft))
    }

    @Test
    fun `不同草稿序列互不影响`() {
        val bvTracker = PreviewRequestTracker()
        val searchTracker = PreviewRequestTracker()
        val bvDraftId = bvTracker.newDraftId()
        val bvRequest = bvTracker.begin(bvDraftId)

        assertTrue(bvTracker.isCurrent(bvRequest, VideoImportState(input = "BV1GJ411x7h7", draftId = bvDraftId)))

        // 搜索预览自己的请求不会让 BV 的请求过期
        searchTracker.newDraftId()
        searchTracker.begin(searchTracker.newDraftId())
        assertTrue(bvTracker.isCurrent(bvRequest, VideoImportState(input = "BV1GJ411x7h7", draftId = bvDraftId)))
    }

    @Test
    fun `真实章节可编辑且不会覆盖清空或多P草稿`() {
        val json = requireNotNull(javaClass.getResource("/BV1GV411M7oL-chapters.json")).readText()
        val video = info().copy(durationMs = 2292000L)
        val response = BiliJson.instance.decodeFromString<ChapterResponse>(json)
        val chapters = response.segments(video.durationMs)
        val preview = VideoImportState().withPreviewInfo(video, chapters)
        assertTrue(preview.fromChapters)
        assertEquals(listOf(0L, 111L, 393L, 689L, 1169L, 1411L, 1963L, 2127L),
            preview.splitSegments.map { it.startMs / 1000 })
        assertEquals("Scuttle Buttin", preview.splitSegments.first().title)
        assertEquals("Stang's Swang", preview.splitSegments.last().title)
        assertTrue(response.segments(2127000L).isEmpty())
        assertTrue(VideoImportState(splitEdited = true).withPreviewInfo(video, chapters).splitText.isEmpty())
        assertTrue(VideoImportState().withPreviewInfo(info(pageCount = 2), chapters).splitText.isEmpty())
    }
}
