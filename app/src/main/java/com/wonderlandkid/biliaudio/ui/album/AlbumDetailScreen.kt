package com.wonderlandkid.biliaudio.ui.album

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.ui.components.CoverPickerSheet
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.SectionHeader
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.TrackTrimDialog
import com.wonderlandkid.biliaudio.ui.layers.CoverGlowBackground
import com.wonderlandkid.biliaudio.ui.theme.rememberAlbumCoverAppearance
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils
import com.wonderlandkid.biliaudio.ui.theme.Dimens

/**
 * 专辑详情页：大封面 + 标题/艺术家/BVID 胶囊 + 总时长/曲目数 + 操作按钮 + 分曲列表。
 *
 * 系统栏：与 AppNavHost 约定一致 —— 由外层 Scaffold 的 `innerPadding` 统一处理，
 * 页面内 TopAppBar / 列表都不重复添加系统栏 inset。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    /** 要展示的专辑 id */
    albumId: Long,
    /** 顶部返回 */
    onBack: () -> Unit,
    /** 编辑分割点（单视频来源） */
    onOpenSplitEditor: (Long) -> Unit,
    /** 编辑分 P 标题（多 P 来源） */
    onOpenTrackNameEditor: (Long) -> Unit,
    onImportAlbumLyrics: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlbumDetailViewModel = appViewModel { container ->
        AlbumDetailViewModel(
            albumId = albumId,
            albumRepository = container.albumRepository,
            biliRepository = container.biliRepository,
            playbackController = container.playbackController,
            libraryArchiveRepository = container.libraryArchiveRepository,
            appContext = container.appContext,
            albumCoverRepository = container.albumCoverRepository,
            audioCacheRepository = container.audioCacheRepository,
            localAlbumImporter = container.localAlbumImporter,
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showRemoveCacheDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEditInfo by rememberSaveable { mutableStateOf(false) }
    var showLoudness by rememberSaveable { mutableStateOf(false) }
    if (showLoudness) com.wonderlandkid.biliaudio.ui.settings.LoudnessOverride("album:$albumId") { showLoudness = false }
    var showTrimDialog by rememberSaveable { mutableStateOf(false) }
    // 「换封面」共享组件（相册 / 网易云 / 恢复 B 站）
    var showCoverPicker by remember { mutableStateOf(false) }
    // 封面大图欣赏
    var showCoverViewer by remember { mutableStateOf(false) }
    val saveCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg"),
    ) { uri ->
        if (uri != null) viewModel.saveCoverTo(uri)
    }
    // 导出专辑文件：系统文件选择器（CreateDocument，默认文件名 <专辑名>-biliaudio.json）
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportAlbumTo(uri)
    }
    val localFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.restoreLocalAccess(uri)
    }

    // 删除成功后自动返回上一页
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }
    // 一次性提示 → Snackbar
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    BiliDetailScaffold(
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        actions = {
            AlbumDetailActions(
                isLocalAlbum = state.album?.isLocal == true,
                isRefreshing = state.isRefreshing,
                isRestoringLocalAccess = state.isRestoringLocalAccess,
                isExporting = state.isExporting,
                isSavingInfo = state.isSavingInfo,
                isCaching = state.isCaching,
                isRemovingCache = state.isRemovingCache,
                cachedPages = state.cachedAudio.cachedPageCount,
                totalPages = state.cacheTotalPages,
                cachedQuality = state.cachedAudio.audioQualityLabel,
                showHiResUpgrade = state.cachedAudio.hasAny &&
                    state.cachedAudio.audioQualityLabel != StreamSelector.qualityLabel(StreamSelector.HI_RES_ID),
                menuEnabled = state.album != null && !state.isDeleting,
                onMenuClick = { menuExpanded = true },
                menuExpanded = menuExpanded,
                onMenuDismiss = { menuExpanded = false },
                onRefresh = {
                    menuExpanded = false
                    viewModel.refreshVideoInfo()
                },
                onRestoreLocalAccess = {
                    menuExpanded = false
                    localFolderLauncher.launch(null)
                },
                onEditInfo = {
                    menuExpanded = false
                    viewModel.dismissSaveInfoError()
                    showEditInfo = true
                },
                isApplyingAlbumTrim = state.isApplyingAlbumTrim,
                onLoudness = { menuExpanded = false; showLoudness = true },
                onTrim = {
                    menuExpanded = false
                    showTrimDialog = true
                },
                onExport = {
                    menuExpanded = false
                    state.album?.let { album -> exportLauncher.launch(buildExportFileName(album.title)) }
                },
                onImportLyrics = {
                    menuExpanded = false
                    onImportAlbumLyrics(albumId)
                },
                onToggleCache = {
                    menuExpanded = false
                    if (state.cacheTotalPages > 0 && state.cachedAudio.cachedPageCount >= state.cacheTotalPages) {
                        showRemoveCacheDialog = true
                    } else {
                        viewModel.cacheAudio()
                    }
                },
                onUpgradeCache = {
                    menuExpanded = false
                    viewModel.cacheAudio(upgradeToHiRes = true)
                },
                onDelete = {
                    menuExpanded = false
                    showDeleteDialog = true
                },
            )
        },
    ) { innerPadding ->
        val album = state.album
        when {
            state.isLoading -> LoadingBox(modifier = Modifier.padding(innerPadding))
            album == null -> EmptyState(
                title = "专辑不存在",
                description = "可能已被删除，或数据加载失败",
                modifier = Modifier.padding(innerPadding),
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> Column(Modifier.fillMaxSize().padding(innerPadding)) {
                if (state.isCaching) {
                    AlbumCacheProgress(state, onCancel = viewModel::cancelAudioCache)
                }
                AlbumDetailContent(
                    album = album,
                    tracks = state.tracks,
                    isMultiPage = state.tracks.any { it.hasOwnSource },
                    currentTrackId = state.currentTrackId,
                    isPlaying = state.isPlaying,
                    isThisAlbumPlaying = state.isThisAlbumPlaying,
                    isApplyingCover = state.isApplyingCover,
                    onPlayAll = viewModel::playAll,
                    onPlayTrack = viewModel::playTrack,
                    onOpenSplitEditor = { onOpenSplitEditor(album.id) },
                    onOpenTrackNameEditor = { onOpenTrackNameEditor(album.id) },
                    onChangeCover = { showCoverPicker = true },
                    onOpenCover = { showCoverViewer = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showRemoveCacheDialog) {
        BiliDestructiveConfirmation(
            title = "删除专辑音频缓存？",
            description = "会删除此专辑已缓存的所有分 P。需要换成 Hi-Res 时可使用「升级音频缓存至 Hi-Res」。",
            confirmLabel = "删除缓存",
            onDismiss = { showRemoveCacheDialog = false },
            onConfirm = {
                showRemoveCacheDialog = false
                viewModel.removeAudioCache()
            },
        )
    }

    val albumForDialog = state.album
    if (showEditInfo && albumForDialog != null) {
        EditAlbumInfoDialog(
            album = albumForDialog,
            saving = state.isSavingInfo,
            error = state.saveInfoError,
            onDismiss = { showEditInfo = false },
            onSave = { title, artist ->
                viewModel.saveAlbumInfo(title, artist) { showEditInfo = false }
            },
        )
    }
    if (showTrimDialog && albumForDialog != null) {
        val trackCount = state.tracks.size
        TrackTrimDialog(
            title = "整张专辑音量微调",
            description = if (trackCount > 0) {
                "影响《${albumForDialog.title}》的 $trackCount 首曲目，会覆盖这张专辑现有的逐曲音量微调；以后仍可单曲单独修改。"
            } else {
                "影响《${albumForDialog.title}》整张专辑（未分割，按一首播放），会覆盖这张专辑现有的音量微调；以后仍可单曲单独修改。"
            },
            confirmLabel = "应用到整张专辑",
            onDismiss = { showTrimDialog = false },
            onApply = { level ->
                showTrimDialog = false
                viewModel.applyAlbumTrackTrim(level)
            },
        )
    }
    if (showDeleteDialog && albumForDialog != null) {
        BiliDestructiveConfirmation(
            title = "删除专辑？",
            description = if (albumForDialog.isLocal) {
                "从音乐库移除《${albumForDialog.title}》。手机文件夹中的音频会保留。"
            } else {
                "《${albumForDialog.title}》及其分曲信息会一起删除，此操作不可撤销。"
            },
            confirmLabel = "删除",
            busyLabel = "正在删除…",
            busy = state.isDeleting,
            error = state.deleteError,
            onConfirm = viewModel::deleteAlbum,
            onDismiss = {
                showDeleteDialog = false
                viewModel.dismissDeleteError()
            },
        )
    }

    // 更换封面弹层（共享组件，内部不写库；选中后由 ViewModel 保存并写库）
    val pickerAlbum = state.album
    if (pickerAlbum != null) {
        CoverPickerSheet(
            visible = showCoverPicker,
            title = "更换专辑封面",
            defaultQuery = "${pickerAlbum.title} ${pickerAlbum.artist}".trim(),
            currentCoverModel = pickerAlbum.coverModel(),
            allowRestoreBilibili = !pickerAlbum.isLocal && pickerAlbum.coverLocalPath != null,
            onDismiss = { showCoverPicker = false },
            onPick = { pick: CoverPick ->
                showCoverPicker = false
                viewModel.applyCover(pickerAlbum.id, pick)
            },
        )
        if (showCoverViewer) {
            CoverViewerDialog(
                album = pickerAlbum,
                isApplyingCover = state.isApplyingCover,
                onDismiss = { showCoverViewer = false },
                onChangeCover = {
                    showCoverViewer = false
                    showCoverPicker = true
                },
                onSaveCover = {
                    showCoverViewer = false
                    saveCoverLauncher.launch(buildCoverFileName(pickerAlbum.title))
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.AlbumDetailActions(
    isLocalAlbum: Boolean,
    isRefreshing: Boolean,
    isRestoringLocalAccess: Boolean,
    isExporting: Boolean,
    isSavingInfo: Boolean,
    isCaching: Boolean,
    isRemovingCache: Boolean,
    cachedPages: Int,
    totalPages: Int,
    cachedQuality: String?,
    showHiResUpgrade: Boolean,
    menuEnabled: Boolean,
    onMenuClick: () -> Unit,
    menuExpanded: Boolean,
    onMenuDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onRestoreLocalAccess: () -> Unit,
    onEditInfo: () -> Unit,
    isApplyingAlbumTrim: Boolean,
    onLoudness: () -> Unit,
    onTrim: () -> Unit,
    onExport: () -> Unit,
    onToggleCache: () -> Unit,
    onUpgradeCache: () -> Unit,
    onImportLyrics: () -> Unit,
    onDelete: () -> Unit,
) {
    if (isRefreshing || isRestoringLocalAccess || isExporting || isRemovingCache) {
        CircularProgressIndicator(
            modifier = Modifier
                .padding(end = Spacing.sm)
                .size(20.dp),
            strokeWidth = 2.dp,
        )
    }
    IconButton(onClick = onMenuClick) {
        Icon(Icons.Rounded.MoreVert, contentDescription = "专辑操作")
    }
    DropdownMenu(expanded = menuExpanded, onDismissRequest = onMenuDismiss) {
        DropdownMenuItem(
            text = { Text("更改专辑信息") },
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            enabled = menuEnabled && !isRefreshing && !isSavingInfo,
            onClick = onEditInfo,
        )
        DropdownMenuItem(
            text = { Text("整张专辑音量微调") },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
            },
            enabled = menuEnabled && !isApplyingAlbumTrim,
            onClick = onTrim,
        )
        DropdownMenuItem(text = { Text("响度归一化") }, enabled = menuEnabled, onClick = onLoudness)
        HorizontalDivider()
        if (isLocalAlbum) {
            DropdownMenuItem(
                text = { Text("重新授权原文件夹") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                enabled = menuEnabled && !isRestoringLocalAccess,
                onClick = onRestoreLocalAccess,
            )
        } else {
            DropdownMenuItem(
                text = { Text("刷新视频信息") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                enabled = menuEnabled && !isRefreshing && !isCaching && !isSavingInfo,
                onClick = onRefresh,
            )
            DropdownMenuItem(
                text = {
                    Text(
                        cacheActionLabel(
                            isCaching = isCaching,
                            isRemovingCache = isRemovingCache,
                            cachedPages = cachedPages,
                            totalPages = totalPages,
                            cachedQuality = cachedQuality,
                        ),
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
                enabled = menuEnabled && !isCaching && !isRemovingCache,
                onClick = onToggleCache,
            )
            if (showHiResUpgrade) {
                DropdownMenuItem(
                    text = { Text("升级音频缓存至 Hi-Res") },
                    leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
                    enabled = menuEnabled && !isCaching && !isRemovingCache,
                    onClick = onUpgradeCache,
                )
            }
        }
        DropdownMenuItem(
            text = { Text("导入专辑歌词") },
            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
            enabled = menuEnabled,
            onClick = onImportLyrics,
        )
        if (!isLocalAlbum) {
            DropdownMenuItem(
                text = { Text("导出专辑文件") },
                leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
                enabled = menuEnabled && !isExporting,
                onClick = onExport,
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("删除专辑", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            enabled = menuEnabled && !isCaching && !isRemovingCache && !isRestoringLocalAccess,
            onClick = onDelete,
        )
    }
}

/**
 * 缓存菜单文案：
 * - 未缓存：「缓存整张专辑音频（N 个分P）」
 * - 部分缓存：「补缓存音频（已缓存 x/y 分P）」
 * - 全部缓存：「删除专辑音频缓存（192K · x 个分P）」
 * 下载进度显示在专辑内容上方。
 */
private fun cacheActionLabel(
    isCaching: Boolean,
    isRemovingCache: Boolean,
    cachedPages: Int,
    totalPages: Int,
    cachedQuality: String?,
): String = when {
    isCaching -> "正在缓存…"
    isRemovingCache -> "正在删除缓存…"
    totalPages > 0 && cachedPages >= totalPages -> {
        val detail = listOfNotNull(
            cachedQuality?.takeIf { it.isNotBlank() },
            "${cachedPages} 个分P",
        ).joinToString(" · ")
        "删除专辑音频缓存（$detail）"
    }
    cachedPages > 0 -> "补缓存音频（已缓存 $cachedPages/$totalPages 分P）"
    totalPages > 0 -> "缓存整张专辑音频（$totalPages 个分P）"
    else -> "缓存整张专辑音频"
}

@Composable
private fun AlbumCacheProgress(state: AlbumDetailUiState, onCancel: () -> Unit) {
    val progress = state.cacheProgress
    val fraction = progress?.totalBytes?.takeIf { it > 0L }?.let { total ->
        (progress.downloadedBytes.toFloat() / total).coerceIn(0f, 1f)
    }
    val caption = when {
        state.isCancellingCache -> "正在清理未完成的文件"
        progress == null -> "准备下载…"
        else -> buildString {
            append("第 ${progress.pageIndex} / ${progress.pageCount} 个分 P")
            fraction?.let { append(" · ${(it * 100).toInt()}%") }
            state.cacheRemainingSeconds?.let {
                val remaining = if (it < 60) "$it 秒" else "${(it + 59) / 60} 分钟"
                append(" · 本分 P 约剩 $remaining")
            }
        }
    }
    BiliGroup(
        modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    when {
                        state.isCancellingCache -> "正在取消…"
                        state.cacheIsUpgrade -> "正在升级 Hi-Res 缓存"
                        else -> "正在缓存音频"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onCancel, enabled = !state.isCancellingCache) { Text("取消") }
        }
        if (fraction == null || state.isCancellingCache) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AlbumDetailContent(
    album: Album,
    tracks: List<Track>,
    isMultiPage: Boolean,
    currentTrackId: Long?,
    isPlaying: Boolean,
    isThisAlbumPlaying: Boolean,
    isApplyingCover: Boolean,
    onPlayAll: () -> Unit,
    onPlayTrack: (Long) -> Unit,
    onOpenSplitEditor: () -> Unit,
    onOpenTrackNameEditor: () -> Unit,
    onChangeCover: () -> Unit,
    onOpenCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // 视差进度：首项可见时按滚动距离 0..1，之后固定为 1（不再生效）。
    val parallax by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 700f).coerceIn(0f, 1f)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Spacing.xxl),
    ) {
        item(key = "hero") {
            AlbumHero(
                album = album,
                trackCount = tracks.size,
                isMultiPage = isMultiPage,
                onOpenCover = onOpenCover,
                parallax = parallax,
            )
        }
        item(key = "actions") {
            AlbumPlayButton(isThisAlbumPlaying, tracks.isNotEmpty() || !album.isLocal, onPlayAll)
        }
        item(key = "tracksHeader") {
            val editNames = album.isLocal || isMultiPage
            SectionHeader(
                title = "曲目",
                actionLabel = when {
                    editNames && tracks.isEmpty() -> null
                    album.isLocal -> "编辑曲目名"
                    isMultiPage -> "编辑分 P 标题"
                    else -> "编辑分割点"
                },
                onAction = if (editNames) onOpenTrackNameEditor else onOpenSplitEditor,
                subtitle = when {
                    editNames && tracks.isEmpty() -> "0 首"
                    tracks.isEmpty() -> "未分割 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
                    else -> "${tracks.size} 首 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
                },
            )
        }
        if (tracks.isEmpty()) {
            item(key = "tracksEmpty") {
                EmptyState(
                    title = if (album.isLocal || isMultiPage) "暂无曲目" else "尚未分割",
                    description = if (album.isLocal || isMultiPage) {
                        "该专辑尚未导入曲目。"
                    } else {
                        "整张专辑会按一首歌播放。可编辑分割点添加曲目。"
                    },
                )
            }
        } else {
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                TrackRow(
                    title = track.title,
                    subtitle = if (album.isLocal) "第 ${index + 1} 首" else {
                        "第 ${index + 1} 首 · 从 ${TimeUtils.formatDuration(track.startMs)} 开始"
                    },
                    durationMs = track.durationMs,
                    onClick = { onPlayTrack(track.id) },
                    index = index,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}

/** 大封面 + 专辑元信息。 */
@Composable
private fun AlbumHero(
    album: Album,
    trackCount: Int,
    isMultiPage: Boolean,
    onOpenCover: () -> Unit,
    parallax: Float,
) {
    val cover = rememberAlbumCoverAppearance(album.coverModel())
    Box(Modifier.fillMaxWidth()) {
        CoverGlowBackground(cover, opacity = 1f, modifier = Modifier.matchParentSize(), fadeEdges = true)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .aspectRatio(1f)
                    // 视差时封面会放大并下移，必须裁在圆角容器内，否则会溢出压到标题。
                    .clip(RoundedCornerShape(Dimens.heroCorner))
                    .clickable(onClick = onOpenCover),
            ) {
                CoverImage(
                    // 支持用户自定义本地封面（album.coverModel() 优先本地 File，回退 B 站 URL）
                    url = album.coverModel(),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // v0.75.0：滚动视差——放大 18% 抵消下移，保证上下都不露空隙。
                            val scale = 1f + 0.18f * parallax
                            scaleX = scale
                            scaleY = scale
                            translationY = size.height * 0.05f * parallax
                        },
                    cornerRadius = Dimens.heroCorner,
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            Text(
                text = album.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.md))
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MetadataChip(text = if (album.isLocal) "本地专辑" else album.bvid)
                if (isMultiPage) {
                    MetadataChip(text = "${album.pageCount} 个分 P")
                } else if (album.pageCount > 1) {
                    MetadataChip(text = "P${album.page}/${album.pageCount}")
                }
                MetadataChip(
                    text = if (trackCount == 0) {
                        "未分割 · ${TimeUtils.formatDuration(album.durationMs)}"
                    } else {
                        "$trackCount 首 · ${TimeUtils.formatDuration(album.durationMs)}"
                    },
                )
            }
        }
    }
}

/** 小胶囊标签（BV 号 / 分 P / 时长曲目数）。 */
@Composable
private fun MetadataChip(text: String) {
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs + 2.dp),
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// 导出文件工具
// ---------------------------------------------------------------------------

/** SAF 默认文件名里专辑名部分的最大长度。 */
private const val MAX_EXPORT_TITLE_LENGTH = 60

/** 文件系统非法字符：`/ \ : * ? " < > |` + 不可见控制字符。 */
private val ILLEGAL_FILE_NAME_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

/** 连续空白（含换行/制表），文件名里压缩成单个空格。 */
private val FILE_NAME_WHITESPACE = Regex("""\s+""")

/**
 * 生成 SAF 默认文件名：`<安全化专辑名>-biliaudio.json`。
 *
 * 去掉文件系统非法字符、压缩空白，标题部分最长 [MAX_EXPORT_TITLE_LENGTH] 个字符；
 * 标题为空时回退为 "album"。
 */
private fun buildExportFileName(albumTitle: String): String {
    val sanitized = albumTitle
        .replace(ILLEGAL_FILE_NAME_CHARS, "")
        .replace(FILE_NAME_WHITESPACE, " ")
        .trim()
        .trim('.')
        .take(MAX_EXPORT_TITLE_LENGTH)
        .trim()
        .ifBlank { "album" }
    return "$sanitized-biliaudio.json"
}

/** 封面大图欣赏：大图 + 保存封面 / 换封面。 */
@Composable
private fun CoverViewerDialog(
    album: Album,
    isApplyingCover: Boolean,
    onDismiss: () -> Unit,
    onChangeCover: () -> Unit,
    onSaveCover: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = Color.White,
                        )
                    }
                }
                CoverImage(
                    url = album.coverModel(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(24.dp)),
                    cornerRadius = 24.dp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Button(
                        onClick = onSaveCover,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(Spacing.xs))
                        Text("保存封面")
                    }
                    Button(
                        onClick = onChangeCover,
                        enabled = !isApplyingCover,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(Spacing.xs))
                        Text(if (isApplyingCover) "更新中…" else "换封面")
                    }
                }
            }
        }
    }
}

/** 保存封面时的文件名：去掉文件系统非法字符。 */
private fun buildCoverFileName(title: String): String {
    val safe = title.trim()
        .replace(Regex("""[/\\:*?"<>|]"""), "_")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(60)
        .ifBlank { "cover" }
    return "$safe-cover.jpg"
}


@Composable
private fun EditAlbumInfoDialog(
    album: Album,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var title by rememberSaveable(album.id) { mutableStateOf(album.title) }
    var artist by rememberSaveable(album.id) { mutableStateOf(album.artist) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("更改专辑信息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("专辑名称") },
                    singleLine = true,
                    enabled = !saving,
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("艺术家") },
                    singleLine = true,
                    enabled = !saving,
                )
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && title.isNotBlank(), onClick = { onSave(title, artist) }) {
                Text(if (saving) "正在保存…" else "保存")
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AlbumPlayButton(replay: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .heightIn(min = height),
        shapes = ButtonDefaults.shapesFor(height),
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
    ) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(ButtonDefaults.iconSizeFor(height)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(if (replay) "重新播放" else "播放全部", style = ButtonDefaults.textStyleFor(height))
    }
}
