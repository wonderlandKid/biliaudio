package com.wonderlandkid.biliaudio.ui.album

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliActionMenuItem
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.ui.components.CoverPickerSheet
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.LoudnessMenuItem
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import com.wonderlandkid.biliaudio.ui.components.SongSelection
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.template.rememberMessageHost
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 专辑详情页：大封面 + 标题/艺术家 + 总时长/曲目数 + 操作按钮 + 分曲列表。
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
    val snackbarHostState = rememberMessageHost(state.message, viewModel::consumeMessage)
    var menuExpanded by remember { mutableStateOf(false) }
    var showRemoveCacheDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEditInfo by rememberSaveable { mutableStateOf(false) }
    var showLoudness by rememberSaveable { mutableStateOf(false) }
    var showMusicActions by remember { mutableStateOf(false) }
    val selection = remember { SongSelection() }
    if (showLoudness) com.wonderlandkid.biliaudio.ui.settings.LoudnessOverride("album:$albumId") { showLoudness = false }
    // 「换封面」共享组件（相册 / 网易云 / 恢复 B 站）
    var showCoverPicker by remember { mutableStateOf(false) }
    // 封面大图欣赏
    var showCoverViewer by remember { mutableStateOf(false) }
    val saveCoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg"),
    ) { uri ->
        if (uri != null) viewModel.saveCoverTo(uri)
    }
    // 导出专辑 ZIP：系统文件选择器（CreateDocument，默认文件名 <专辑名>-biliaudio.zip）
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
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

    BiliDetailScaffold(
        onBack = onBack,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        actions = {
            val menuAction: (() -> Unit) -> () -> Unit = { action ->
                {
                    menuExpanded = false
                    action()
                }
            }
            AlbumDetailActions(
                state = state,
                menuExpanded = menuExpanded,
                onMenuClick = { menuExpanded = true },
                onMenuDismiss = { menuExpanded = false },
                actions = AlbumDetailMenuActions(
                    onRefresh = menuAction(viewModel::refreshVideoInfo),
                    onRestoreLocalAccess = menuAction { localFolderLauncher.launch(null) },
                    onEditTracks = menuAction {
                        if (state.album?.isLocal == true || state.isMultiPage) {
                            onOpenTrackNameEditor(albumId)
                        } else onOpenSplitEditor(albumId)
                    },
                    onEditInfo = menuAction {
                        viewModel.dismissSaveInfoError()
                        showEditInfo = true
                    },
                    onAddTo = menuAction {
                        selection.clear()
                        showMusicActions = true
                    },
                    onLoudness = menuAction { showLoudness = true },
                    onExport = menuAction {
                        state.album?.let { album -> exportLauncher.launch(buildExportFileName(album.title)) }
                    },
                    onImportLyrics = menuAction { onImportAlbumLyrics(albumId) },
                    onToggleCache = menuAction {
                        if (state.cacheTotalPages > 0 && state.cachedAudio.cachedPageCount >= state.cacheTotalPages) {
                            showRemoveCacheDialog = true
                        } else {
                            viewModel.cacheAudio()
                        }
                    },
                    onUpgradeCache = menuAction { viewModel.cacheAudio(upgradeToHiRes = true) },
                    onDelete = menuAction { showDeleteDialog = true },
                ),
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
                selection.Toolbar()
                AlbumDetailContent(
                    album = album,
                    tracks = state.tracks,
                    playback = state.playback,
                    onPlayAlbum = viewModel::playAlbum,
                    onPlayTrack = viewModel::playTrack,
                    onOpenCover = { showCoverViewer = true },
                    selection = selection,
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
    if (showMusicActions && albumForDialog != null) {
        MusicActions(album = albumForDialog, onDismiss = { showMusicActions = false })
    }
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
            initialQuery = "${pickerAlbum.title} ${pickerAlbum.artist}".trim(),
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

private val AlbumDetailUiState.isMultiPage get() = tracks.any { it.hasOwnSource }

private class AlbumDetailMenuActions(
    val onRefresh: () -> Unit,
    val onRestoreLocalAccess: () -> Unit,
    val onEditTracks: () -> Unit,
    val onEditInfo: () -> Unit,
    val onAddTo: () -> Unit,
    val onLoudness: () -> Unit,
    val onExport: () -> Unit,
    val onImportLyrics: () -> Unit,
    val onToggleCache: () -> Unit,
    val onUpgradeCache: () -> Unit,
    val onDelete: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.AlbumDetailActions(
    state: AlbumDetailUiState,
    menuExpanded: Boolean,
    onMenuClick: () -> Unit,
    onMenuDismiss: () -> Unit,
    actions: AlbumDetailMenuActions,
) {
    val isLocalAlbum = state.album?.isLocal == true
    val showHiResUpgrade = state.cachedAudio.hasStandardAudio
    val menuEnabled = state.album != null && !state.isDeleting
    if (state.isRefreshing || state.isRestoringLocalAccess || state.isExporting || state.isRemovingCache) {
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
        BiliActionMenuItem(
            label = "更改专辑信息",
            icon = Icons.Rounded.Edit,
            enabled = menuEnabled && !state.isRefreshing && !state.isSavingInfo,
            onClick = actions.onEditInfo,
        )
        BiliActionMenuItem(
            label = when {
                isLocalAlbum -> "编辑曲目名"
                state.isMultiPage -> "编辑分 P 标题"
                else -> "编辑分割点"
            },
            icon = Icons.AutoMirrored.Rounded.List,
            enabled = menuEnabled && (!isLocalAlbum || state.tracks.isNotEmpty()),
            onClick = actions.onEditTracks,
        )
        BiliActionMenuItem(
            label = "整张专辑加入队列或歌单",
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            enabled = menuEnabled,
            onClick = actions.onAddTo,
        )
        LoudnessMenuItem(enabled = menuEnabled, onClick = actions.onLoudness)
        HorizontalDivider()
        if (isLocalAlbum) {
            BiliActionMenuItem(
                label = "重新授权原文件夹",
                icon = Icons.Rounded.Refresh,
                enabled = menuEnabled && !state.isRestoringLocalAccess,
                onClick = actions.onRestoreLocalAccess,
            )
        } else {
            state.album?.let { album ->
                val context = LocalContext.current
                val page = when {
                    state.isMultiPage -> " · ${album.pageCount} 个分 P"
                    album.pageCount > 1 -> " · P${album.page}/${album.pageCount}"
                    else -> ""
                }
                BiliActionMenuItem("复制 ${album.bvid}$page", Icons.Rounded.ContentCopy) {
                    onMenuDismiss()
                    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@BiliActionMenuItem
                    clipboard.setPrimaryClip(ClipData.newPlainText("BV 号", album.bvid))
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "已复制 BV 号", Toast.LENGTH_SHORT).show()
                }
            }
            BiliActionMenuItem(
                label = "刷新视频信息",
                icon = Icons.Rounded.Refresh,
                enabled = menuEnabled && !state.isRefreshing && !state.isCaching && !state.isSavingInfo,
                onClick = actions.onRefresh,
            )
            BiliActionMenuItem(
                label = cacheActionLabel(
                    isCaching = state.isCaching,
                    isRemovingCache = state.isRemovingCache,
                    cachedPages = state.cachedAudio.cachedPageCount,
                    totalPages = state.cacheTotalPages,
                    cachedQuality = state.cachedAudio.audioQualityLabel,
                ),
                icon = Icons.Rounded.FileDownload,
                enabled = menuEnabled && !state.isCaching && !state.isRemovingCache,
                onClick = actions.onToggleCache,
            )
            if (showHiResUpgrade) {
                BiliActionMenuItem(
                    label = "升级音频缓存至 Hi-Res",
                    icon = Icons.Rounded.FileDownload,
                    enabled = menuEnabled && !state.isCaching && !state.isRemovingCache,
                    onClick = actions.onUpgradeCache,
                )
            }
        }
        BiliActionMenuItem(
            label = "导入专辑歌词",
            icon = Icons.Rounded.FileDownload,
            enabled = menuEnabled,
            onClick = actions.onImportLyrics,
        )
        if (!isLocalAlbum) {
            BiliActionMenuItem(
                label = "导出专辑 ZIP",
                icon = Icons.Rounded.FileDownload,
                enabled = menuEnabled && !state.isExporting,
                onClick = actions.onExport,
            )
        }
        HorizontalDivider()
        BiliActionMenuItem(
            label = "删除专辑",
            icon = Icons.Rounded.DeleteOutline,
            destructive = true,
            enabled = menuEnabled && !state.isCaching && !state.isRemovingCache && !state.isRestoringLocalAccess,
            onClick = actions.onDelete,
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
 * 生成 SAF 默认文件名：`<安全化专辑名>-biliaudio.zip`。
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
    return "$sanitized-biliaudio.zip"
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
