package com.wonderlandkid.biliaudio.ui.album

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import kotlinx.coroutines.launch

/**
 * 分曲编辑页：把整段专辑音频按时间点切成歌曲。
 *
 * 功能：
 * - 已有分割点列表（时间 + 歌名），可编辑 / 删除 / 按时间排序；
 * - 新增分割点：手动输入 `mm:ss` 或点「用当前位置」取播放器专辑绝对进度（四舍五入到 0.5s）；
 * - 保存前校验严格递增 / 不超专辑时长，通过后调用 [com.wonderlandkid.biliaudio.data.repository.AlbumRepository.replaceTracks]；
 * - 提供试听预览（[com.wonderlandkid.biliaudio.player.PlaybackController.previewDraft]）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitEditorScreen(
    /** 要编辑的专辑 id */
    albumId: Long,
    /** 顶部返回 */
    onBack: () -> Unit,
    /** 保存成功后的回调（默认等同返回上一页） */
    onSaved: () -> Unit = onBack,
    modifier: Modifier = Modifier,
    viewModel: SplitEditorViewModel = appViewModel { container ->
        SplitEditorViewModel(
            albumId = albumId,
            albumRepository = container.albumRepository,
            playbackController = container.playbackController,
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editingKey by remember { mutableStateOf<Long?>(null) }
    val requestBack: () -> Unit = {
        if (state.isSaving) {
            scope.launch { snackbarHostState.showSnackbar("正在保存分割点，请稍候") }
        } else {
            onBack()
        }
    }
    BackHandler(enabled = state.isSaving, onBack = requestBack)

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    BiliDetailScaffold(
        onBack = requestBack,
        title = "编辑分割点",
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        actions = {
            TextButton(onClick = viewModel::saveSplit, enabled = state.canSave) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("保存")
                }
            }
        },
    ) { innerPadding ->
        val album = state.album
        when {
            state.isLoading -> LoadingBox(modifier = Modifier.padding(innerPadding))
            album == null -> EmptyState(
                title = "专辑不存在",
                description = "可能已被删除，无法编辑分割点",
                modifier = Modifier.padding(innerPadding),
                actionLabel = "返回",
                onAction = requestBack,
            )

            else -> SplitEditorContent(
                album = album,
                state = state,
                actions = SplitEditorActions(
                    onTimeInputChange = viewModel::onTimeInputChange,
                    onTitleInputChange = viewModel::onTitleInputChange,
                    onUseCurrentPosition = viewModel::useCurrentPlaybackPosition,
                    onAddSegment = viewModel::addSegment,
                    onSort = viewModel::sortByTime,
                    onOpenTextImport = viewModel::openTextImport,
                    onEditSegment = { key -> editingKey = key },
                    onDeleteSegment = viewModel::deleteSegment,
                    onPreviewSegment = viewModel::preview,
                    onNudge = viewModel::nudge,
                    onLoop = viewModel::toggleLoop,
                ),
                modifier = Modifier.padding(innerPadding),
            )
        }
    }

    val editingDraft = state.segments.firstOrNull { draft -> draft.key == editingKey }
    if (editingDraft != null) {
        EditSegmentDialog(
            draft = editingDraft,
            albumDurationMs = state.album?.durationMs ?: 0L,
            existingStartMs = state.segments
                .asSequence()
                .filter { draft -> draft.key != editingDraft.key }
                .map { draft -> draft.startMs }
                .toSet(),
            onDismiss = { editingKey = null },
            onConfirm = { startMs, title ->
                viewModel.updateSegment(editingDraft.key, startMs, title)
                editingKey = null
            },
        )
    }

    // 「文本导入分割点」弹窗：粘贴 → 实时识别 → 替换 / 追加
    if (state.textImportVisible) {
        TextImportDialog(
            text = state.textImportText,
            result = state.textImportResult,
            timeFormat = state.textImportTimeFormat,
            existingSegmentCount = state.segments.size,
            albumDurationMs = state.album?.durationMs ?: 0L,
            onTimeFormatChange = viewModel::onTextImportTimeFormatChange,
            onTextChange = viewModel::onTextImportInputChange,
            onDismiss = viewModel::dismissTextImport,
            onImport = { replace ->
                viewModel.importSegmentsFromText(state.textImportText, replace)
            },
        )
    }
}
