package com.wonderlandkid.biliaudio.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumArtwork
import com.wonderlandkid.biliaudio.ui.components.AlbumCard
import com.wonderlandkid.biliaudio.ui.components.AmbientBackdrop
import com.wonderlandkid.biliaudio.ui.components.ArtworkCaption
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.components.EditorialEmptyRow
import com.wonderlandkid.biliaudio.ui.components.EditorialSectionHeader
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.Hairline
import com.wonderlandkid.biliaudio.ui.components.IndexNumber
import com.wonderlandkid.biliaudio.ui.components.ListBottomSpacer
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.TextAction
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.rememberArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import com.wonderlandkid.biliaudio.util.TimeUtils

/**
 * 发现页（v0.29.0 编辑式重设计）。
 *
 * 视觉：Editorial + Spatial + Modern Skeuomorphism。
 * - 页面背景是一层极克制的封面氛围（[AmbientBackdrop]：最近播放第一张封面模糊 + 取色光斑）；
 * - 不用卡片：靠「英文 overline + 中文衬线标题 + 细 hairline + 留白 + 封面墙」建立层次；
 * - 最近播放横向封面墙、听歌统计编辑式榜单、歌单极简行、随机专辑双列封面墙。
 *
 * 结构（自上而下）保持不变：
 * 页头 + 未登录提示 + 四个只露前四的听歌区块（最近播放 / 听歌统计 / 我的歌单 / 随机专辑）；
 * 详情统一从区块右上角「查看全部」进入，随机专辑用「换一批 / 导入」。
 * 搜索只保留在音乐库，发现页不再重复放搜索栏。
 */
@Composable
fun HomeScreen(
    onOpenAlbum: (Long) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenStats: () -> Unit,
    onOpenRecentAlbums: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = appViewModel { container ->
        HomeViewModel(
            albumRepository = container.albumRepository,
            authRepository = container.authRepository,
            playlistRepository = container.playlistRepository,
            statsRepository = container.playbackStatsRepository,
            settingsRepository = container.settingsRepository,
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeContent(
        state = state,
        onOpenAlbum = onOpenAlbum,
        onOpenLogin = onOpenLogin,
        onOpenImport = onOpenImport,
        onOpenPlaylists = onOpenPlaylists,
        onOpenPlaylist = onOpenPlaylist,
        onOpenStats = onOpenStats,
        onOpenRecentAlbums = onOpenRecentAlbums,
        onShuffleAlbums = viewModel::shuffleRandomAlbums,
        onStatsModeChange = viewModel::setHomeStatsMode,
        modifier = modifier,
    )
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    onOpenAlbum: (Long) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenStats: () -> Unit,
    onOpenRecentAlbums: () -> Unit,
    onShuffleAlbums: () -> Unit,
    onStatsModeChange: (HomeStatsMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Spatial 层：用最近播放的第一张封面做页面氛围（模糊 + 取色光斑，非常克制）。
    val ambientCover = state.recentAlbums.firstOrNull()?.coverModel()
    val ambient = rememberArtworkAmbient(ambientCover)

    AmbientBackdrop(
        ambient = ambient,
        coverModel = ambientCover,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = BiliLayout.pageBottom),
        ) {
            item(key = "header", contentType = "header") {
                HomeHeader(statsText = state.statsText)
            }
            if (!state.isLoggedIn) {
                item(key = "loginBanner", contentType = "login") {
                    LoginRow(onOpenLogin = onOpenLogin)
                }
            }
            when {
                state.isLoading -> item(key = "loading", contentType = "loading") {
                    LoadingBox(modifier = Modifier.padding(vertical = Spacing.xxl))
                }

                state.errorMessage != null -> item(key = "error", contentType = "error") {
                    EmptyState(
                        title = "加载失败",
                        description = state.errorMessage,
                        modifier = Modifier.padding(vertical = Spacing.xl),
                    )
                }

                else -> {
                    item(key = "recent", contentType = "recent") {
                        Box(modifier = Modifier.entrance(order = 0)) {
                            RecentPreviewSection(
                                albums = state.recentAlbums,
                                onOpenAlbum = onOpenAlbum,
                                onOpenAll = onOpenRecentAlbums,
                            )
                        }
                    }
                    item(key = "stats", contentType = "stats") {
                        Box(modifier = Modifier.entrance(order = 1)) {
                            StatsPreviewSection(
                                mode = state.statsMode,
                                albums = state.statsAlbums,
                                tracks = state.statsTracks,
                                onModeChange = onStatsModeChange,
                                onOpenAlbum = onOpenAlbum,
                                onOpenAll = onOpenStats,
                            )
                        }
                    }
                    item(key = "playlists", contentType = "playlists") {
                        Box(modifier = Modifier.entrance(order = 2)) {
                            PlaylistsPreviewSection(
                                playlists = state.playlists,
                                onOpenPlaylist = onOpenPlaylist,
                                onOpenAll = onOpenPlaylists,
                            )
                        }
                    }
                    item(key = "random", contentType = "random") {
                        Box(modifier = Modifier.entrance(order = 3)) {
                            RandomAlbumsSection(
                                albums = state.randomAlbums,
                                onOpenAlbum = onOpenAlbum,
                                onShuffle = onShuffleAlbums,
                                onImport = onOpenImport,
                            )
                        }
                    }
                    item(key = "bottomSpace", contentType = "spacer") {
                        ListBottomSpacer(extra = 24)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(statsText: String) {
    BiliPageHeader(
        title = "发现",
        overline = "YOUR COLLECTION",
        subtitle = statsText,
    )
}

// ---------------------------------------------------------------------------
// 区块：最近播放（横向封面墙）
// ---------------------------------------------------------------------------

@Composable
private fun RecentPreviewSection(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    onOpenAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            overline = "RECENTLY PLAYED",
            title = "最近播放",
            action = { TextAction(label = "查看全部", onClick = onOpenAll) },
        )
        if (albums.isEmpty()) {
            EditorialEmptyRow(text = "还没有最近播放记录。")
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                contentPadding = PaddingValues(horizontal = BiliLayout.pageHorizontal),
            ) {
                items(
                    items = albums,
                    key = { album -> album.id },
                    contentType = { "recentAlbum" },
                ) { album ->
                    RecentAlbumShelfItem(
                        album = album,
                        onClick = { onOpenAlbum(album.id) },
                    )
                }
            }
        }
    }
}

/** 封面墙单元：148dp 封面悬在页面上，下方两行「专辑名 / 艺术家」编辑式 caption。 */
@Composable
private fun RecentAlbumShelfItem(
    album: Album,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(BiliLayout.shelfArtwork)
            .clickable(onClick = onClick),
    ) {
        AlbumArtwork(
            url = album.coverModel(),
            modifier = Modifier.size(BiliLayout.shelfArtwork),
            cornerRadius = 4.dp,
            elevation = BiliElevation.artwork,
        )
        Spacer(Modifier.height(Spacing.sm))
        ArtworkCaption(title = album.title, subtitle = album.artist)
    }
}

// ---------------------------------------------------------------------------
// 区块：听歌统计（编辑式排名榜）
// ---------------------------------------------------------------------------

@Composable
private fun StatsPreviewSection(
    mode: HomeStatsMode,
    albums: List<HomeStatsAlbum>,
    tracks: List<HomeStatsTrack>,
    onModeChange: (HomeStatsMode) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            overline = "LISTENING",
            title = "听歌统计",
            subtitle = when (mode) {
                HomeStatsMode.ALBUM_LISTEN_TIME -> "按专辑累计收听时长"
                HomeStatsMode.TRACK_PLAY_COUNT -> "按歌曲播放次数"
            },
            action = { TextAction(label = "查看全部", onClick = onOpenAll) },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.pageHorizontal),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatsModeOption(
                label = "专辑时长",
                selected = mode == HomeStatsMode.ALBUM_LISTEN_TIME,
                onClick = { onModeChange(HomeStatsMode.ALBUM_LISTEN_TIME) },
            )
            StatsModeOption(
                label = "歌曲次数",
                selected = mode == HomeStatsMode.TRACK_PLAY_COUNT,
                onClick = { onModeChange(HomeStatsMode.TRACK_PLAY_COUNT) },
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        when (mode) {
            HomeStatsMode.ALBUM_LISTEN_TIME -> {
                if (albums.isEmpty()) {
                    EditorialEmptyRow(text = "播放一些音乐后，这里会显示 Top 专辑。")
                } else {
                    Column(modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal)) {
                        albums.take(4).forEachIndexed { index, stat ->
                            if (index > 0) {
                                Hairline()
                            }
                            AlbumStatsRow(
                                index = index,
                                stat = stat,
                                onClick = { onOpenAlbum(stat.album.id) },
                            )
                        }
                    }
                }
            }

            HomeStatsMode.TRACK_PLAY_COUNT -> {
                if (tracks.isEmpty()) {
                    EditorialEmptyRow(text = "播放一些音乐后，这里会显示 Top 歌曲。")
                } else {
                    Column(modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal)) {
                        tracks.take(4).forEachIndexed { index, stat ->
                            if (index > 0) {
                                Hairline()
                            }
                            TrackStatsRow(
                                index = index,
                                stat = stat,
                                onClick = { onOpenAlbum(stat.song.album.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 统计口径切换：不用 M3 FilterChip，改成两个文字选项。
 *
 * 选中：强调色 + 文字下方 2dp 短线；未选：低对比文字。
 * 颜色/短线都用 [BiliMotion] token 的曲线过渡（不是 LinearEasing）。
 */
@Composable
private fun StatsModeOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    val contentColor by animateColorAsState(
        targetValue = if (selected) extras.accent else extras.textSecondary,
        animationSpec = tween(durationMillis = BiliMotion.Short4, easing = BiliMotion.Emphasized),
        label = "statsModeColor",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = BiliMotion.Short4, easing = BiliMotion.Emphasized),
        label = "statsModeIndicator",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = contentColor,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.xs)
            .drawBehind {
                if (indicatorAlpha > 0f) {
                    val stroke = 2.dp.toPx()
                    drawRect(
                        color = extras.accent.copy(alpha = indicatorAlpha),
                        topLeft = Offset(0f, size.height - stroke),
                        size = Size(size.width, stroke),
                    )
                }
            },
    )
}

/** 榜单大序号（01 / 02…）：衬线数字 + 低对比色，编辑式榜单的视觉锚点。 */
@Composable
private fun RankNumber(index: Int) {
    Text(
        text = (index + 1).toString().padStart(2, '0'),
        style = BiliType.trackIndex.copy(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            lineHeight = 28.sp,
        ),
        color = LocalBiliExtras.current.textTertiary,
        modifier = Modifier.width(34.dp),
    )
}

@Composable
private fun AlbumStatsRow(
    index: Int,
    stat: HomeStatsAlbum,
    onClick: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankNumber(index = index)
        Spacer(Modifier.width(Spacing.md))
        AlbumArtwork(
            url = stat.album.coverModel(),
            modifier = Modifier.size(BiliLayout.listCoverSize),
            cornerRadius = BiliLayout.listCoverCorner,
            elevation = BiliElevation.control,
        )
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stat.album.title,
                style = MaterialTheme.typography.titleSmall,
                color = extras.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stat.album.artist,
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Text(
            text = TimeUtils.formatHumanDuration(stat.listenedMs),
            style = BiliType.timecode,
            color = extras.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun TrackStatsRow(
    index: Int,
    stat: HomeStatsTrack,
    onClick: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RankNumber(index = index)
        Spacer(Modifier.width(Spacing.md))
        AlbumArtwork(
            url = stat.song.coverModel(),
            modifier = Modifier.size(BiliLayout.listCoverSize),
            cornerRadius = BiliLayout.listCoverCorner,
            elevation = BiliElevation.control,
        )
        Spacer(Modifier.width(Spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stat.song.track.title,
                style = MaterialTheme.typography.titleSmall,
                color = extras.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${stat.song.album.artist} · ${stat.song.album.title}",
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Text(
            text = "${stat.playCount} 次",
            style = BiliType.timecode,
            color = extras.textSecondary,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// 区块：我的歌单（极简行）
// ---------------------------------------------------------------------------

@Composable
private fun PlaylistsPreviewSection(
    playlists: List<Playlist>,
    onOpenPlaylist: (Long) -> Unit,
    onOpenAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            overline = "PLAYLISTS",
            title = "我的歌单",
            action = { TextAction(label = "查看全部", onClick = onOpenAll) },
        )
        if (playlists.isEmpty()) {
            EditorialEmptyRow(text = "还没有歌单，点「查看全部」新建。")
        } else {
            Column(modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal)) {
                playlists.take(4).forEachIndexed { index, playlist ->
                    if (index > 0) {
                        Hairline()
                    }
                    PlaylistPreviewRow(
                        index = index,
                        playlist = playlist,
                        onClick = { onOpenPlaylist(playlist.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistPreviewRow(
    index: Int,
    playlist: Playlist,
    onClick: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(extras.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            IndexNumber(index = index, color = extras.accent)
        }
        Spacer(Modifier.width(Spacing.lg))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmall,
                color = extras.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${playlist.trackCount} 首歌曲",
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = extras.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// 区块：随机专辑（双列封面墙）
// ---------------------------------------------------------------------------

@Composable
private fun RandomAlbumsSection(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    onShuffle: () -> Unit,
    onImport: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    Column(modifier = Modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            overline = "DISCOVER",
            title = "随机专辑",
            action = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextAction(
                        label = "换一批",
                        onClick = onShuffle,
                        // 空库时换一批没有内容可换：弱化成低对比文字（仍可点击，行为不变）。
                        color = if (albums.isEmpty()) extras.textTertiary else extras.accent,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    TextAction(label = "导入", onClick = onImport)
                }
            },
        )
        if (albums.isEmpty()) {
            EditorialEmptyRow(
                text = "还没有专辑，导入一张开始随机推荐。",
                actionLabel = "导入专辑",
                onAction = onImport,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BiliLayout.pageHorizontal),
                verticalArrangement = Arrangement.spacedBy(BiliLayout.gridGap),
            ) {
                albums.chunked(2).forEach { rowAlbums ->
                    Row(horizontalArrangement = Arrangement.spacedBy(BiliLayout.gridGap)) {
                        rowAlbums.forEach { album ->
                            AlbumCard(
                                album = album,
                                onClick = { onOpenAlbum(album.id) },
                                modifier = Modifier.weight(1f),
                                showArtist = true,
                            )
                        }
                        if (rowAlbums.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 未登录提示：不用卡片/色块 banner，只留一行文字 + 文字操作，由 hairline 分隔
// ---------------------------------------------------------------------------

@Composable
private fun LoginRow(onOpenLogin: () -> Unit) {
    val extras = LocalBiliExtras.current
    Column(modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal)) {
        Spacer(Modifier.height(Spacing.lg))
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "未登录 B 站账号",
                    style = MaterialTheme.typography.titleSmall,
                    color = extras.textPrimary,
                )
                Text(
                    text = "登录后可解锁更高音质与画质",
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textSecondary,
                )
            }
            TextAction(label = "去登录", onClick = onOpenLogin)
        }
        Hairline()
    }
}
