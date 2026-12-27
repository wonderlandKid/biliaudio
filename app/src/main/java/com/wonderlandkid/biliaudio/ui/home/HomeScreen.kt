package com.wonderlandkid.biliaudio.ui.home

import com.wonderlandkid.biliaudio.ui.stats.AlbumListeningUi
import com.wonderlandkid.biliaudio.ui.stats.TrackPlayUi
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.player.AlbumPick
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumHeroCarousel
import com.wonderlandkid.biliaudio.ui.components.BiliAlbumRow
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.components.BiliSection
import com.wonderlandkid.biliaudio.ui.components.BiliSectionContainer
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.RecommendationCarousel
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.horizontalSwipeSwitch
import com.wonderlandkid.biliaudio.ui.components.BiliChoiceButtons
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.EntranceTracker
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import com.wonderlandkid.biliaudio.ui.theme.rememberListEntranceModifier
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.TimeUtils

/**
 * 发现页。
 *
 * 结构：标题 + 未登录提示 + 四个预览区块：
 * 今日推荐 / 最近播放 / 听歌统计 / 我的歌单；详情统一从区块右上角进入。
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
    /** 由 AppNavHost 持有：从发现页进入详情再返回时保持滚动位置。 */
    listState: LazyListState = rememberLazyListState(),
    viewModel: HomeViewModel = appViewModel { container ->
        HomeViewModel(
            albumRepository = container.albumRepository,
            authRepository = container.authRepository,
            playlistRepository = container.playlistRepository,
            statsRepository = container.playbackStatsRepository,
            settingsRepository = container.settingsRepository,
            discovery = container.discovery,
            playback = container.playbackController,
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
        onRefreshPicks = viewModel::refreshPicks,
        onPlayPick = viewModel::playPick,
        onStatsModeChange = viewModel::setHomeStatsMode,
        listState = listState,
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
    onRefreshPicks: () -> Unit,
    onPlayPick: (Long) -> Unit,
    onStatsModeChange: (HomeStatsMode) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val miniPlayerInset = com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset.current
    val firstScreenEntrance = remember { mutableSetOf<Int>() }
    val statsEntranceTracker = remember(state.statsMode) { EntranceTracker() }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        // 迷你条可见时页面内容从其后面滚过，底部留出迷你条高度，滚到底最后一项不会被挡住。
        contentPadding = PaddingValues(top = Spacing.md, bottom = Spacing.lg + miniPlayerInset),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item(key = "header") { HomeHeader(onOpenImport) }
        if (!state.isLoggedIn) {
            item(key = "loginBanner") { LoginBanner(onOpenLogin = onOpenLogin) }
        }
        when {
            state.isLoading -> item(key = "loading") {
                LoadingBox(modifier = Modifier.padding(vertical = Spacing.xxl))
            }

            state.errorMessage != null -> item(key = "error") {
                EmptyState(
                    title = "加载失败",
                    description = state.errorMessage,
                    modifier = Modifier.padding(vertical = Spacing.xl),
                )
            }

            else -> {
                item(key = "recommendations") {
                    Box(modifier = homeEntranceModifier(0, firstScreenEntrance)) {
                        RecommendationsSection(
                            recommendations = state.recommendations,
                            onOpenAlbum = onOpenAlbum,
                            onPlayPick = onPlayPick,
                            onRefresh = onRefreshPicks,
                            onImport = onOpenImport,
                        )
                    }
                }
                item(key = "recent") {
                    Box(modifier = homeEntranceModifier(1, firstScreenEntrance)) {
                        RecentPreviewSection(
                            albums = state.recentAlbums,
                            onOpenAlbum = onOpenAlbum,
                            onOpenAll = onOpenRecentAlbums,
                        )
                    }
                }
                item(key = "stats") {
                    Box(modifier = homeEntranceModifier(2, firstScreenEntrance)) {
                        StatsPreviewSection(
                            mode = state.statsMode,
                            albums = state.statsAlbums,
                            tracks = state.statsTracks,
                            onModeChange = onStatsModeChange,
                            onOpenAlbum = onOpenAlbum,
                            onOpenAll = onOpenStats,
                            entranceTracker = statsEntranceTracker,
                        )
                    }
                }
                item(key = "playlists") {
                    Box(modifier = homeEntranceModifier(3, firstScreenEntrance)) {
                        PlaylistsPreviewSection(
                            playlists = state.playlists,
                            totalCount = state.playlistCount,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenAll = onOpenPlaylists,
                        )
                    }
                }
                item(key = "bottomSpace") {
                    Spacer(Modifier.height(Spacing.xxl))
                }
            }
        }
    }
}

@Composable
private fun homeEntranceModifier(order: Int, played: MutableSet<Int>): Modifier =
    if (remember { played.add(order) }) Modifier.entrance(order = order) else Modifier

@Composable
private fun HomeHeader(onImport: () -> Unit) {
    BiliPageHeader(title = "发现") {
        TextButton(onClick = onImport) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text("导入专辑")
        }
    }
}

@Composable
private fun RecommendationsSection(
    recommendations: List<AlbumPick>,
    onOpenAlbum: (Long) -> Unit,
    onPlayPick: (Long) -> Unit,
    onRefresh: () -> Unit,
    onImport: () -> Unit,
) {
    val picks = recommendations.take(3)
    BiliSection(
        title = "今日推荐",
        subtitle = if (picks.isEmpty()) {
            "根据最近播放和听歌偏好挑选"
        } else {
            "根据最近播放和听歌偏好挑选 ${picks.size} 张"
        },
        container = BiliSectionContainer.Plain,
        actions = {
            TextButton(onClick = onRefresh, enabled = picks.size > 1) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(Spacing.xxs))
                Text("换一批")
            }
        },
    ) {
        if (picks.isEmpty()) {
            SectionEmptyRow(
                text = "暂无可推荐的专辑，离线时请使用本地或完整缓存的专辑。",
                actionLabel = "导入专辑",
                onAction = onImport,
            )
        } else {
            RecommendationCarousel(
                items = picks,
                onOpenAlbum = onOpenAlbum,
                onPlayAlbum = onPlayPick,
            )
        }
    }
}

@Composable
private fun PlaylistsPreviewSection(
    playlists: List<Playlist>,
    totalCount: Int,
    onOpenPlaylist: (Long) -> Unit,
    onOpenAll: () -> Unit,
) {
    BiliSection(
        title = "我的歌单",
        subtitle = if (totalCount > 0) "$totalCount 个歌单" else "自己整理播放列表",
        actions = {
            TextButton(onClick = onOpenAll) { Text("查看全部") }
        },
    ) {
        if (playlists.isEmpty()) {
            SectionEmptyRow("还没有歌单，点「查看全部」新建。")
        } else {
            playlists.take(4).forEach { playlist ->
                BiliGroupItem(
                    title = playlist.name,
                    subtitle = "${playlist.trackCount} 首歌曲",
                    onClick = { onOpenPlaylist(playlist.id) },
                    leading = {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun StatsModeButtons(mode: HomeStatsMode, onModeChange: (HomeStatsMode) -> Unit) {
    BiliChoiceButtons(
        labels = HomeStatsMode.entries.map { it.label },
        selectedIndex = mode.ordinal,
        onSelect = { onModeChange(HomeStatsMode.entries[it]) },
        modifier = Modifier.padding(horizontal = BiliLayout.groupItemHorizontal)
            .padding(top = 20.dp, bottom = Spacing.sm),
    )
}

@Composable
private fun StatsPreviewSection(
    mode: HomeStatsMode,
    albums: List<AlbumListeningUi>,
    tracks: List<TrackPlayUi>,
    onModeChange: (HomeStatsMode) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenAll: () -> Unit,
    entranceTracker: EntranceTracker,
) {
    BiliSection(
        title = "听歌统计",
        subtitle = when (mode) {
            HomeStatsMode.ALBUM_LISTEN_TIME -> "按专辑累计收听时长"
            HomeStatsMode.TRACK_PLAY_COUNT -> "按歌曲播放次数"
        },
        actions = {
            TextButton(onClick = onOpenAll) { Text("查看全部") }
        },
    ) {
        fun switchMode(target: HomeStatsMode?, source: String) {
            if (target == null || target == mode) return
            Diag.log(DiagTag.STATS, "home stats mode=${target.name} source=$source")
            onModeChange(target)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalSwipeSwitch(
                    onSwipeNext = { switchMode(HomeStatsMode.entries.getOrNull(mode.ordinal + 1), "swipe") },
                    onSwipePrevious = { switchMode(HomeStatsMode.entries.getOrNull(mode.ordinal - 1), "swipe") },
                ),
        ) {
            StatsModeButtons(mode, onModeChange = { switchMode(it, "button") })
            Column {
                when (mode) {
                    HomeStatsMode.ALBUM_LISTEN_TIME -> {
                        if (albums.isEmpty()) {
                            Box(modifier = rememberListEntranceModifier(0, entranceTracker)) {
                                SectionEmptyRow("播放一些音乐后，这里会显示 Top 专辑。")
                            }
                        } else {
                            albums.take(4).forEachIndexed { index, stat ->
                                BiliAlbumRow(
                                    album = stat.album,
                                    onClick = { onOpenAlbum(stat.album.id) },
                                    modifier = rememberListEntranceModifier(index, entranceTracker),
                                    trailingText = TimeUtils.formatHumanDuration(stat.listenedMs),
                                )
                            }
                        }
                    }

                    HomeStatsMode.TRACK_PLAY_COUNT -> {
                        if (tracks.isEmpty()) {
                            Box(modifier = rememberListEntranceModifier(0, entranceTracker)) {
                                SectionEmptyRow("播放一些歌曲后，这里会显示 Top 歌曲。")
                            }
                        } else {
                            tracks.take(4).forEachIndexed { index, stat ->
                                BiliGroupItem(
                                    title = stat.song.track.title,
                                    subtitle = "${stat.song.album.artist} · ${stat.song.album.title}",
                                    onClick = { onOpenAlbum(stat.song.album.id) },
                                    modifier = rememberListEntranceModifier(index, entranceTracker),
                                    leading = {
                                        CoverImage(
                                            url = stat.song.coverModel(),
                                            modifier = Modifier.size(48.dp),
                                            cornerRadius = 12.dp,
                                        )
                                    },
                                    trailing = {
                                        Text(
                                            text = "${stat.playCount} 次",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentPreviewSection(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    onOpenAll: () -> Unit,
) {
    // v0.65.0（M3E）：最近播放改横向卡片 rail，让发现页第一屏有"大图 + 横向浏览"的节奏，
    // 不再和下面三个区块一样是纵向行。T1 结构例外已登记 docs/PAGE_INVENTORY.md §5。
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.pageHorizontal)
                .padding(vertical = BiliLayout.sectionHeaderVertical),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "最近播放", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "最近听过的专辑",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onOpenAll) { Text("查看全部") }
        }
        if (albums.isEmpty()) {
            BiliSection(title = "", container = BiliSectionContainer.Plain) {
                SectionEmptyRow("还没有最近播放记录。")
            }
        } else {
            AlbumHeroCarousel(
                albums = albums.take(6),
                onOpenAlbum = onOpenAlbum,
            )
        }
    }
}

@Composable
private fun SectionEmptyRow(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** 未登录提示条：点击去扫码登录。 */
@Composable
private fun LoginBanner(onOpenLogin: () -> Unit) {
    Surface(
        modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        BiliNavigationRow(
            title = "去登录",
            subtitle = "登录 B 站账号可使用更高音质",
            icon = Icons.AutoMirrored.Rounded.Login,
            foregroundColor = MaterialTheme.colorScheme.onPrimaryContainer,
            onClick = onOpenLogin,
        )
    }
}
