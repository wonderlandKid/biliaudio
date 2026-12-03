package com.wonderlandkid.biliaudio.ui.imports

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wonderlandkid.biliaudio.data.impl.LocalAlbumImporter
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.components.BiliContentTabs
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.SearchField
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@Composable
internal fun importViewModel(
    owner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current),
): ImportViewModel {
    val container = rememberAppContainer()
    return viewModel(
        viewModelStoreOwner = owner,
        factory = viewModelFactory {
            initializer {
                ImportViewModel(
                    albumRepository = container.albumRepository,
                    biliRepository = container.biliRepository,
                    libraryArchiveRepository = container.libraryArchiveRepository,
                    albumCoverRepository = container.albumCoverRepository,
                    appContext = container.appContext,
                    localAlbumImporter = container.localAlbumImporter,
                )
            }
        },
    )
}

internal enum class ImportReviewSource { BV, SEARCH }

@Composable
internal fun ImportScreen(
    onBack: () -> Unit,
    onOpenReview: (ImportReviewSource) -> Unit,
    onImported: (Long) -> Unit,
    viewModel: ImportViewModel = importViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }
    val localFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.importLocalFolder(uri)
    }

    BiliDetailScaffold(onBack = onBack, title = "导入专辑", snackbarHostState = snackbarHostState) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            BiliContentTabs(
                labels = ImportTab.entries.map { it.label },
                selectedIndex = state.selectedTab.ordinal,
                onSelect = { index ->
                    focusManager.clearFocus()
                    viewModel.selectTab(ImportTab.entries[index])
                },
            )
            Spacer(Modifier.height(Spacing.sm))
            Box(Modifier.weight(1f)) {
                when (state.selectedTab) {
                    ImportTab.BV -> BvImportTab(
                        state = state.bv,
                        onInputChange = viewModel::updateBvInput,
                        onParse = {
                            focusManager.clearFocus()
                            if (viewModel.openBvReview()) onOpenReview(ImportReviewSource.BV)
                        },
                    )
                    ImportTab.BATCH -> ArchiveImportContent(state.archive, viewModel)
                    ImportTab.LOCAL -> LocalAlbumImportTab(
                        state = state,
                        onPickFolder = { localFolderPicker.launch(null) },
                        onOpenAlbum = onImported,
                    )
                    ImportTab.SEARCH -> SearchImportTab(
                        state = state,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSearch = {
                            focusManager.clearFocus()
                            viewModel.search()
                        },
                        onOpenPreview = { item ->
                            focusManager.clearFocus()
                            viewModel.openSearchPreview(item)
                            onOpenReview(ImportReviewSource.SEARCH)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArchiveImportScreen(
    onBack: () -> Unit,
    viewModel: ImportViewModel = importViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }
    BiliDetailScaffold(onBack = onBack, title = "归档导入", snackbarHostState = snackbarHostState) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            ArchiveImportContent(state.archive, viewModel)
        }
    }
}

@Composable
private fun ArchiveImportContent(state: ArchiveImportState, viewModel: ImportViewModel) {
    val focusManager = LocalFocusManager.current
    // 部分文件管理器将文本归档标记为 octet-stream。
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.loadArchiveFile(uri)
    }
    ArchiveImportTab(
        state = state,
        sampleSegmentJson = viewModel.sampleSegmentJson,
        onModeSelect = viewModel::setArchiveMode,
        onTextChange = viewModel::updateArchiveText,
        onPickFile = { filePicker.launch(arrayOf("*/*")) },
        onPreview = {
            focusManager.clearFocus()
            viewModel.previewArchive()
        },
        onImport = {
            focusManager.clearFocus()
            viewModel.importArchive()
        },
        onClear = viewModel::clearArchive,
    )
}

@Composable
private fun BvImportTab(
    state: VideoImportState,
    onInputChange: (String) -> Unit,
    onParse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = ImportListPadding,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        // ---- 输入区 ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    OutlinedTextField(
                        value = state.input,
                        onValueChange = onInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("BV 号 / 视频链接") },
                        placeholder = { Text("BV1GJ411x7h7 或视频链接") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        leadingIcon = {
                            Icon(Icons.Rounded.Link, contentDescription = null)
                        },
                        trailingIcon = if (state.input.isNotEmpty()) {
                            {
                                IconButton(onClick = { onInputChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空")
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onParse() }),
                    )
                    Text(
                        text = "支持 BV 号（如 BV1GJ411x7h7）或完整视频链接" +
                            "（bilibili.com/video/BV...）；短链 b23.tv 暂不支持。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onParse,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = state.input.isNotBlank(),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(if (state.info != null) "继续复核" else "解析预览")
                    }
                }
            }
        }


    }
}

// ---------------------------------------------------------------------------
// Tab 内容：归档 / 批量导入
// ---------------------------------------------------------------------------

@Composable
private fun ArchiveImportTab(
    state: ArchiveImportState,
    sampleSegmentJson: String,
    onModeSelect: (ArchiveImportMode) -> Unit,
    onTextChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onPreview: () -> Unit,
    onImport: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = state.preview
    val report = state.report
    val lineCount = remember(state.text) {
        state.text.lines().count { it.isNotBlank() }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = ImportListPadding,
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        // ---- 导入模式 ----
        item {
            ArchiveModeSelector(mode = state.mode, onSelect = onModeSelect)
        }

        // ---- 输入区：选择文件 / 粘贴内容 ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = "选择文件或粘贴内容",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = state.text,
                        onValueChange = onTextChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp),
                        placeholder = {
                            Text("在此粘贴归档 JSON 或旧格式文本")
                        },
                        minLines = 8,
                        maxLines = 14,
                        shape = MaterialTheme.shapes.medium,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                    // 文件读取 + 清空 + 行数
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = onPickFile,
                            enabled = !state.isReadingFile,
                            shape = MaterialTheme.shapes.extraLarge,
                        ) {
                            if (state.isReadingFile) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(Spacing.sm))
                                Text("读取中…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.FileOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(Spacing.sm))
                                Text("选择文件")
                            }
                        }
                        TextButton(
                            onClick = onClear,
                            enabled = state.text.isNotBlank() || preview != null || report != null,
                        ) {
                            Text("清空")
                        }
                        Spacer(Modifier.weight(1f))
                        if (lineCount > 0) {
                            Text(
                                text = "$lineCount 行",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.fileName != null) {
                        Text(
                            text = "已读取：${state.fileName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onPreview,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = state.canPreview,
                        shape = MaterialTheme.shapes.large,
                    ) {
                        if (state.isPreviewing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text("解析中…")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text("解析预览")
                        }
                    }
                }
            }
        }

        // ---- 格式说明（默认折叠） ----
        item {
            ArchiveFormatGuide(sampleSegmentJson = sampleSegmentJson)
        }

        // ---- 解析中 / 解析预览失败 ----
        if (state.isPreviewing) {
            item { ImportLoadingCard("正在解析归档文件…") }
        }
        val previewError = state.previewError
        if (previewError != null) {
            item {
                ImportErrorCard(
                    message = previewError,
                    title = "解析预览失败",
                    onRetry = onPreview,
                )
            }
        }

        // ---- 预览：格式/统计 + 逐条计划动作 + 解析错误 + 开始导入 ----
        if (preview != null) {
            item { ArchivePreviewCard(preview) }
            if (preview.items.isNotEmpty()) {
                item { ArchiveSubHeader("计划动作（${preview.items.size} 项）") }
                itemsIndexed(
                    items = preview.items,
                    key = { index, item -> "preview_${item.albumKey}_$index" },
                ) { _, item ->
                    ArchivePreviewItemRow(item)
                }
            }
            if (preview.parseErrors.isNotEmpty()) {
                item {
                    ArchiveSubHeader(
                        text = "解析失败的条目（${preview.parseErrors.size}）",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                itemsIndexed(
                    items = preview.parseErrors,
                    key = { index, _ -> "preview_error_$index" },
                ) { _, error ->
                    ArchiveParseErrorRow(error)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Button(
                        onClick = onImport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = state.canImport,
                        shape = MaterialTheme.shapes.large,
                    ) {
                        if (state.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Text("正在导入…")
                        } else {
                            Text("开始导入")
                        }
                    }
                }
            }
        }

        // ---- 导入失败 ----
        val importError = state.importError
        if (importError != null) {
            item {
                ImportErrorCard(
                    message = importError,
                    title = "导入失败",
                    onRetry = onImport,
                )
            }
        }

        // ---- 导入结果报告 ----
        if (report != null) {
            item { ArchiveImportReportCard(report) }
            if (report.items.isNotEmpty()) {
                item { ArchiveSubHeader("逐条结果（${report.items.size} 项）") }
                itemsIndexed(
                    items = report.items,
                    key = { index, item -> "report_${item.albumKey}_$index" },
                ) { _, item ->
                    ArchiveItemResultRow(item)
                }
            }
            if (report.parseErrors.isNotEmpty()) {
                item {
                    ArchiveSubHeader(
                        text = "解析失败的条目（${report.parseErrors.size}）",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                itemsIndexed(
                    items = report.parseErrors,
                    key = { index, _ -> "report_error_$index" },
                ) { _, error ->
                    ArchiveParseErrorRow(error)
                }
            }
        }
    }
}

/** Tab 内小节标题。 */
@Composable
private fun ArchiveSubHeader(
    text: String,
    color: Color? = null,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = color ?: MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = Spacing.xs),
    )
}

// ---------------------------------------------------------------------------
// Tab 内容：搜索导入
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchImportTab(
    state: ImportUiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onOpenPreview: (BiliVideoSearchItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = ImportListPadding,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item {
            SearchField(
                query = state.searchQuery,
                onQueryChange = onQueryChange,
                placeholder = "搜索 B 站视频、专辑",
                onSearch = onSearch,
            )
        }
        item {
            Text(
                text = "在 B 站搜索完整专辑视频，点击结果先预览、再导入。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.xs),
            )
        }

        val searchError = state.searchError
        when {
            state.isSearching -> item { ImportLoadingCard("正在搜索 B 站视频…") }

            searchError != null -> item {
                ImportErrorCard(message = searchError, title = "搜索失败", onRetry = onSearch)
            }

            !state.hasSearched -> item {
                EmptyState(
                    title = "搜索 B 站视频",
                    description = "输入关键词，例如「周杰伦 专辑」「KOKIA 精选集」，先预览再导入。",
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                    },
                )
            }

            state.searchResults.isEmpty() -> item {
                // 空结果可能是关键词无匹配，也可能是风控/接口异常导致的空列表：给一个重试入口
                EmptyState(
                    title = "没有找到相关视频",
                    description = "换个关键词试试，或检查网络后重试。",
                    actionLabel = "重新搜索",
                    onAction = onSearch,
                )
            }

            else -> itemsIndexed(
                items = state.searchResults,
                key = { index, item -> "${item.bvid}_$index" },
            ) { _, item ->
                SearchResultRow(
                    item = item,
                    onClick = { onOpenPreview(item) },
                )
            }
        }
    }
}


@Composable
private fun LocalAlbumImportTab(
    state: ImportUiState,
    onPickFolder: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text("选择专辑文件夹，或选择包含多张专辑的艺术家文件夹。播放时直接读取原文件。")
        Button(onClick = onPickFolder, enabled = !state.isImportingLocal) { Text("选择文件夹") }
        if (state.isImportingLocal) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            Text("正在扫描文件夹…")
        }
        state.localError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.localResult?.let { result ->
            Text(
                text = localImportSummary(result),
                style = MaterialTheme.typography.titleMedium,
            )
            if (result.albums.isNotEmpty()) {
                BiliGroup(contentPadding = PaddingValues(0.dp)) {
                    result.albums.forEach { album ->
                        BiliNavigationRow(
                            icon = Icons.Rounded.LibraryMusic,
                            title = album.title,
                            subtitle = buildString {
                                append(if (album.alreadyImported) "已在音乐库" else "新导入")
                                if (album.metadataIncomplete) append(" · 部分封面或歌词未读取")
                            },
                            detail = "${album.trackCount} 首",
                            onClick = { onOpenAlbum(album.albumId) },
                        )
                    }
                }
            }
            if (result.failures.isNotEmpty()) {
                Text(
                    text = "${result.failures.size} 张专辑未能导入：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                result.failures.take(5).forEach { failure ->
                    Text(
                        text = "${failure.folderName}：${failure.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (result.failures.size > 5) {
                    Text(
                        text = "…还有 ${result.failures.size - 5} 张",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun localImportSummary(result: LocalAlbumImporter.FolderResult): String {
    val single = !result.isArtistFolder && result.albums.size == 1
    if (single) {
        val album = result.albums.first()
        return if (album.alreadyImported) {
            "该专辑已在音乐库中，已恢复文件夹授权"
        } else {
            "已导入《${album.title}》，共 ${album.trackCount} 首"
        }
    }
    return buildString {
        if (result.importedCount == 0) {
            append("${result.existingCount} 张专辑已在音乐库中，已恢复文件夹授权")
        } else {
            append("已导入 ${result.importedCount} 张专辑")
            if (result.existingCount > 0) append("，${result.existingCount} 张已存在")
        }
        if (result.skippedFolders > 0) append("，跳过 ${result.skippedFolders} 个无音频文件夹")
    }
}
