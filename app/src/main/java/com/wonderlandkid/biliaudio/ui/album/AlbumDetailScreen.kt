package com.wonderlandkid.biliaudio.ui.album

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumArtwork
import com.wonderlandkid.biliaudio.ui.components.AmbientBackdrop
import com.wonderlandkid.biliaudio.ui.components.BiliPrimaryButton
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.MetaLine
import com.wonderlandkid.biliaudio.ui.components.Overline
import com.wonderlandkid.biliaudio.ui.components.TactileIconButton
import com.wonderlandkid.biliaudio.ui.components.TextAction
import com.wonderlandkid.biliaudio.ui.components.rememberArtworkAmbient
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.ui.components.CoverPickerSheet
import com.wonderlandkid.biliaudio.ui.components.EditorialSectionHeader
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.ArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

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
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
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

    val ambientAlbum = state.album
    val ambient = rememberArtworkAmbient(ambientAlbum?.coverModel())
    Box(modifier = modifier.fillMaxSize()) {
        if (ambientAlbum != null) {
            AmbientBackdrop(
                ambient = ambient,
                coverModel = ambientAlbum.coverModel(),
                modifier = Modifier.fillMaxSize(),
            )
        }
        BiliDetailScaffold(
            onBack = onBack,
            modifier = Modifier.fillMaxSize(),
            snackbarHostState = snackbarHostState,
            actions = {
                AlbumDetailActions(
                    isRefreshing = state.isRefreshing,
                    isExporting = state.isExporting,
                    isCaching = state.isCaching,
                    cacheProgress = state.cacheProgress,
                    cachedPages = state.cachedAudio.cachedPageCount,
                    totalPages = state.cacheTotalPages,
                    cachedQuality = state.cachedAudio.audioQualityLabel,
                    menuEnabled = state.album != null,
                    onMenuClick = { menuExpanded = true },
                    menuExpanded = menuExpanded,
                    onMenuDismiss = { menuExpanded = false },
                    onRefresh = {
                        menuExpanded = false
                        viewModel.refreshVideoInfo()
                    },
                    onExport = {
                        menuExpanded = false
                        state.album?.let { album -> exportLauncher.launch(buildExportFileName(album.title)) }
                    },
                    onToggleCache = {
                        menuExpanded = false
                        viewModel.toggleAudioCache()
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

                else -> AlbumDetailContent(
                    album = album,
                    tracks = state.tracks,
                    isMultiPage = state.tracks.any { it.hasOwnSource },
                    currentTrackId = state.currentTrackId,
                    isPlaying = state.isPlaying,
                    isThisAlbumPlaying = state.isThisAlbumPlaying,
                    isApplyingCover = state.isApplyingCover,
                    ambient = ambient,
                    onPlayAll = viewModel::playAll,
                    onPlayTrack = viewModel::playTrack,
                    onOpenSplitEditor = { onOpenSplitEditor(album.id) },
                    onOpenTrackNameEditor = { onOpenTrackNameEditor(album.id) },
                    onChangeCover = { showCoverPicker = true },
                    onOpenCover = { showCoverViewer = true },
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }

    val albumForDialog = state.album
    if (showDeleteDialog && albumForDialog != null) {
        DeleteAlbumDialog(
            albumTitle = albumForDialog.title,
            deleting = state.isDeleting,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                viewModel.deleteAlbum()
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
            allowRestoreBilibili = pickerAlbum.coverLocalPath != null,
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
    isRefreshing: Boolean,
    isExporting: Boolean,
    isCaching: Boolean,
    cacheProgress: Float?,
    cachedPages: Int,
    totalPages: Int,
    cachedQuality: String?,
    menuEnabled: Boolean,
    onMenuClick: () -> Unit,
    menuExpanded: Boolean,
    onMenuDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onExport: () -> Unit,
    onToggleCache: () -> Unit,
    onDelete: () -> Unit,
) {
    if (isRefreshing || isExporting || isCaching) {
        CircularProgressIndicator(
            modifier = Modifier
                .padding(end = Spacing.sm)
                .size(20.dp),
            strokeWidth = 2.dp,
        )
    }
    IconButton(onClick = onMenuClick) {
        Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
    }
    DropdownMenu(expanded = menuExpanded, onDismissRequest = onMenuDismiss) {
        DropdownMenuItem(
            text = { Text("刷新视频信息") },
            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
            enabled = menuEnabled && !isRefreshing,
            onClick = onRefresh,
        )
        DropdownMenuItem(
            text = {
                Text(
                    cacheActionLabel(
                        isCaching = isCaching,
                        cacheProgress = cacheProgress,
                        cachedPages = cachedPages,
                        totalPages = totalPages,
                        cachedQuality = cachedQuality,
                    ),
                )
            },
            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
            enabled = menuEnabled && !isCaching,
            onClick = onToggleCache,
        )
        DropdownMenuItem(
            text = { Text("导出专辑文件") },
            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
            enabled = menuEnabled && !isExporting,
            onClick = onExport,
        )
        DropdownMenuItem(
            text = { Text("删除专辑", color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            enabled = menuEnabled,
            onClick = onDelete,
        )
    }
}

/**
 * 缓存菜单文案：
 * - 未缓存：「缓存整张专辑音频（N 个分P）」
 * - 部分缓存：「补缓存音频（已缓存 x/y 分P）」
 * - 全部缓存：「删除专辑音频缓存（192K · x 个分P）」
 * - 下载中：「缓存中 42%…」（总量未知时只显示「缓存中…」）
 */
private fun cacheActionLabel(
    isCaching: Boolean,
    cacheProgress: Float?,
    cachedPages: Int,
    totalPages: Int,
    cachedQuality: String?,
): String = when {
    isCaching -> cacheProgress
        ?.let { progress -> "缓存中 ${(progress * 100).toInt()}%…" }
        ?: "缓存中…"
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
private fun AlbumDetailContent(
    album: Album,
    tracks: List<Track>,
    isMultiPage: Boolean,
    currentTrackId: Long?,
    isPlaying: Boolean,
    isThisAlbumPlaying: Boolean,
    isApplyingCover: Boolean,
    ambient: ArtworkAmbient,
    onPlayAll: () -> Unit,
    onPlayTrack: (Long) -> Unit,
    onOpenSplitEditor: () -> Unit,
    onOpenTrackNameEditor: () -> Unit,
    onChangeCover: () -> Unit,
    onOpenCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = LocalBiliExtras.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = BiliLayout.pageBottom),
    ) {
        item(key = "hero") {
            AlbumHero(
                album = album,
                trackCount = tracks.size,
                isMultiPage = isMultiPage,
                ambient = ambient,
                onOpenCover = onOpenCover,
            )
        }
        item(key = "actions") {
            AlbumActionRow(
                isThisAlbumPlaying = isThisAlbumPlaying,
                isMultiPage = isMultiPage,
                ambient = ambient,
                onPlayAll = onPlayAll,
                onOpenSplitEditor = onOpenSplitEditor,
                onOpenTrackNameEditor = onOpenTrackNameEditor,
                onChangeCover = onChangeCover,
            )
        }
        item(key = "tracksHeader") {
            EditorialSectionHeader(
                overline = "TRACKS",
                title = "曲目",
                subtitle = if (tracks.isEmpty()) {
                    "未分割 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
                } else {
                    "${tracks.size} 首 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
                },
            )
        }
        if (tracks.isEmpty()) {
            item(key = "tracksEmpty") {
                EmptyState(
                    title = "尚未分割",
                    description = "整张专辑会按一首歌播放；可在分曲编辑里添加时间点或粘贴文本",
                    actionLabel = "编辑分割点",
                    onAction = onOpenSplitEditor,
                )
            }
        } else {
            itemsIndexed(
                items = tracks,
                key = { _, track -> track.id },
                contentType = { _, _ -> "track" },
            ) { index, track ->
                TrackRow(
                    title = track.title,
                    subtitle = "第 ${index + 1} 首 · 从 ${TimeUtils.formatDuration(track.startMs)} 开始",
                    durationMs = track.durationMs,
                    onClick = { onPlayTrack(track.id) },
                    index = index,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                )
            }
        }
        item(key = "bottomSpace") {
            Spacer(Modifier.height(BiliLayout.pageBottom))
        }
    }
}

/**
 * 编辑式 Hero：像唱片内页一样的大封面 + 衬线专辑名 + 元信息。
 * 封面直接坐在氛围背景上（无卡片容器），带真实投影与细高光边。
 */
@Composable
private fun AlbumHero(
    album: Album,
    trackCount: Int,
    isMultiPage: Boolean,
    ambient: ArtworkAmbient,
    onOpenCover: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    // 进入详情页时 hero 轻微放大 + 淡入（spring），与页面 push 转场叠加成「封面落位」的连续感。
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(album.id) { entered = true }
    val heroScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = com.wonderlandkid.biliaudio.ui.theme.BiliMotion.expandSpring(),
        label = "albumHeroScale",
    )
    val heroAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = com.wonderlandkid.biliaudio.ui.theme.BiliMotion.HeroEnterMs,
        ),
        label = "albumHeroAlpha",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = BiliLayout.pageHorizontal, end = BiliLayout.pageHorizontal, top = Spacing.lg),
        horizontalAlignment = Alignment.Start,
    ) {
        Overline(text = "ALBUM · 专辑", color = ambient.accent)
        Spacer(Modifier.height(Spacing.md))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = heroScale
                    scaleY = heroScale
                    alpha = heroAlpha
                }
                .clickable(onClick = onOpenCover),
        ) {
            AlbumArtwork(
                url = album.coverModel(),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 6.dp,
                elevation = BiliElevation.artworkHero,
            )
        }
        Spacer(Modifier.height(Spacing.xl))
        Text(
            text = album.title,
            style = MaterialTheme.typography.headlineLarge,
            color = extras.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = extras.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.md))
        MetaLine(
            parts = buildList {
                add(if (trackCount == 0) "未分割" else "$trackCount 首")
                add(TimeUtils.formatDuration(album.durationMs))
                if (isMultiPage) {
                    add("${album.pageCount} 个分 P")
                } else if (album.pageCount > 1) {
                    add("P${album.page}/${album.pageCount}")
                }
                add(album.bvid)
            },
        )
    }
}

/** 编辑式操作行：主操作（播放全部）+ 文字操作（编辑）+ 触感图标（换封面）。 */
@Composable
private fun AlbumActionRow(
    isThisAlbumPlaying: Boolean,
    isMultiPage: Boolean,
    ambient: ArtworkAmbient,
    onPlayAll: () -> Unit,
    onOpenSplitEditor: () -> Unit,
    onOpenTrackNameEditor: () -> Unit,
    onChangeCover: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BiliPrimaryButton(
            text = if (isThisAlbumPlaying) "重新播放" else "播放全部",
            onClick = onPlayAll,
            accent = ambient.accent,
            onAccent = extras.onAccent,
            icon = Icons.Rounded.PlayArrow,
        )
        Spacer(Modifier.weight(1f))
        TextAction(
            label = if (isMultiPage) "编辑分 P 标题" else "编辑分割点",
            onClick = if (isMultiPage) onOpenTrackNameEditor else onOpenSplitEditor,
            color = extras.accent,
        )
        Spacer(Modifier.width(Spacing.sm))
        TactileIconButton(
            icon = Icons.Rounded.PhotoCamera,
            contentDescription = "换封面",
            onClick = onChangeCover,
            size = 44.dp,
            iconSize = 18.dp,
        )
    }
}

/** 删除确认弹窗。 */
@Composable
private fun DeleteAlbumDialog(
    albumTitle: String,
    deleting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        title = { Text("删除专辑") },
        text = { Text("确定要删除《$albumTitle》吗？\n分曲信息会一并删除，此操作不可撤销。") },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !deleting) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !deleting) { Text("取消") }
        },
    )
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
