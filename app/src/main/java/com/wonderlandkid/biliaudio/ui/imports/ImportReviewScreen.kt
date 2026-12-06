package com.wonderlandkid.biliaudio.ui.imports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.ui.components.CoverPickerSheet
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
internal fun ImportReviewScreen(
    source: ImportReviewSource,
    viewModel: ImportViewModel,
    onBack: () -> Unit,
    onImported: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val fromBv = source == ImportReviewSource.BV
    val draft = if (fromBv) state.bv else state.searchPreview
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var showCoverPicker by rememberSaveable { mutableStateOf(false) }

    val requestBack: () -> Unit = {
        val current = viewModel.uiState.value
        val importing = (if (fromBv) current.bv else current.searchPreview)?.isImporting == true
        if (importing) {
            scope.launch { snackbar.showSnackbar("专辑正在导入，请稍候") }
        } else {
            onBack()
        }
    }
    BackHandler(enabled = draft?.isImporting == true, onBack = requestBack)
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    BiliDetailScaffold(onBack = requestBack, title = "导入复核", snackbarHostState = snackbar) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding()
                .verticalScroll(rememberScrollState()).padding(Spacing.lg),
        ) {
            when {
                draft == null -> EmptyReview(onBack)
                draft.isParsing -> ImportLoadingCard("正在解析视频信息…")
                draft.isImporting -> ImportLoadingCard("正在导入专辑…")
                draft.parseError != null -> ImportErrorCard(
                    message = draft.parseError,
                    title = "解析失败",
                    onRetry = if (fromBv) viewModel::parseBvInput else viewModel::retrySearchPreview,
                )
                draft.importedAlbumId != null -> ImportSuccessPanel(
                    state = draft,
                    onOpenAlbum = onImported,
                    onReset = {
                        if (fromBv) viewModel.resetBvImport() else viewModel.dismissSearchPreview()
                        onBack()
                    },
                    resetLabel = if (fromBv) "再导入一个" else "返回搜索",
                )
                draft.info != null -> VideoPreviewCard(
                    state = draft,
                    draftKey = "${source.name}:${draft.draftId}",
                    onAlbumTitleChange = if (fromBv) viewModel::updateBvAlbumTitle else viewModel::updateSearchPreviewTitle,
                    onArtistChange = if (fromBv) viewModel::updateBvArtist else viewModel::updateSearchPreviewArtist,
                    onSplitTextChange = if (fromBv) viewModel::updateBvSplitText else viewModel::updateSearchPreviewSplitText,
                    splitTimeFormat = draft.splitTimeFormat,
                    onSplitTimeFormatChange = if (fromBv) viewModel::updateBvSplitTimeFormat else viewModel::updateSearchPreviewSplitTimeFormat,
                    onImportModeChange = if (fromBv) viewModel::updateBvImportMode else viewModel::updateSearchPreviewImportMode,
                    onOpenVideo = {
                        if (!openBiliVideo(context, draft.info)) {
                            scope.launch { snackbar.showSnackbar("无法打开视频，请安装 B 站客户端或浏览器") }
                        }
                    },
                    onChangeCover = {
                        focus.clearFocus()
                        showCoverPicker = true
                    },
                    onImport = {
                        focus.clearFocus()
                        if (fromBv) viewModel.importBv() else viewModel.importSearchPreview()
                    },
                )
                else -> EmptyReview(onBack)
            }
        }
    }

    if (showCoverPicker && draft?.info != null && !draft.isImporting && draft.importedAlbumId == null) {
        CoverPickerSheet(
            visible = true,
            title = "更换专辑封面",
            defaultQuery = listOf(draft.albumTitle, draft.artist).filter { it.isNotBlank() }.joinToString(" "),
            currentCoverModel = draft.pendingCoverModel,
            allowRestoreBilibili = false,
            onDismiss = { showCoverPicker = false },
            onPick = { pick ->
                if (fromBv) viewModel.updateBvPendingCover(pick) else viewModel.updateSearchPreviewPendingCover(pick)
                showCoverPicker = false
            },
        )
    }
}

@Composable
private fun EmptyReview(onBack: () -> Unit) {
    EmptyState(
        title = "没有可复核的专辑",
        description = "返回上一级重新解析视频。",
        actionLabel = "返回",
        onAction = onBack,
    )
}
