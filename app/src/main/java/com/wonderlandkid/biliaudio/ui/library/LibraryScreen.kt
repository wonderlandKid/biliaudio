package com.wonderlandkid.biliaudio.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumArtwork
import com.wonderlandkid.biliaudio.ui.components.AlbumCard
import com.wonderlandkid.biliaudio.ui.components.Hairline
import com.wonderlandkid.biliaudio.ui.components.Overline
import com.wonderlandkid.biliaudio.ui.components.TextAction
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.PageContentTopPadding
import com.wonderlandkid.biliaudio.ui.components.SearchField
import com.wonderlandkid.biliaudio.ui.components.SongRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import kotlinx.coroutines.launch

/**
 * 音乐库页（v0.6.0 改版）：
 * - 三分类 Tab：歌曲 / 专辑 / 艺术家；
 * - 每个分类按「# / A..Z」分组（中文按拼音），右侧快速索引栏支持点击/拖动定位；
 * - 页头与发现/设置统一用 [BiliPageHeader]；
 * - 搜索时三个 Tab 都按仓库搜索结果展示，并隐藏索引栏。
 *
 * 说明：本页是底部 Tab 页，系统栏 inset 由 AppNavHost 的 Scaffold `innerPadding` 统一处理。
 */
@Composable
fun LibraryScreen(
    /** 点击专辑（跳转专辑详情） */
    onOpenAlbum: (Long) -> Unit,
    /** 点击艺术家（跳转艺术家详情，由 Lead 接路由） */
    onOpenArtist: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = appViewModel { container ->
        LibraryViewModel(container.albumRepository, container.playbackController)
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LibraryContent(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onClearQuery = viewModel::clearQuery,
        onSelectTab = viewModel::selectTab,
        onPlaySong = viewModel::playSong,
        onPlayAll = viewModel::playAllSongs,
        onOpenAlbum = onOpenAlbum,
        onOpenArtist = onOpenArtist,
        modifier = modifier,
    )
}

@Composable
private fun LibraryContent(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onPlaySong: (Int) -> Unit,
    onPlayAll: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = PageContentTopPadding),
        ) {
            BiliPageHeader(title = "音乐库", overline = "YOUR LIBRARY", subtitle = state.headerSubtitle)
            Spacer(Modifier.height(Spacing.lg))
            SearchField(
                query = state.query,
                onQueryChange = onQueryChange,
                modifier = Modifier.padding(horizontal = com.wonderlandkid.biliaudio.ui.theme.BiliLayout.pageHorizontal),
                placeholder = "搜索歌曲、专辑、艺术家",
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        EditorialLibraryTabs(
            selected = state.tab,
            counts = listOf(state.songs.size, state.albums.size, state.artists.size),
            onSelectTab = onSelectTab,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .entrance(
                    order = 0,
                    replayKey = state.tab.ordinal,
                ),
        ) {
            when {
                    state.isLoading -> LoadingBox(modifier = Modifier.padding(top = Spacing.xxl))
                state.errorMessage != null -> EmptyState(
                    title = "加载失败",
                    description = state.errorMessage,
                    modifier = Modifier.padding(top = Spacing.xl),
                )

                state.tab == LibraryTab.SONGS -> SongsTab(
                    songs = state.songs,
                    isSearchActive = state.isSearchActive,
                    query = state.query,
                    currentTrackId = state.currentTrackId,
                    isPlaying = state.isPlaying,
                    onPlaySong = onPlaySong,
                    onPlayAll = onPlayAll,
                    onClearSearch = onClearQuery,
                )

                state.tab == LibraryTab.ALBUMS -> AlbumsTab(
                    albums = state.albums,
                    isSearchActive = state.isSearchActive,
                    query = state.query,
                    onOpenAlbum = onOpenAlbum,
                    onClearSearch = onClearQuery,
                )

                else -> ArtistsTab(
                    artists = state.artists,
                    isSearchActive = state.isSearchActive,
                    query = state.query,
                    onOpenArtist = onOpenArtist,
                    onClearSearch = onClearQuery,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 歌曲 Tab
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongsTab(
    songs: List<TrackWithAlbum>,
    isSearchActive: Boolean,
    query: String,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlaySong: (Int) -> Unit,
    onPlayAll: () -> Unit,
    onClearSearch: () -> Unit,
) {
    if (songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (isSearchActive) {
                EmptyState(
                    title = "没有找到「$query」相关的歌曲",
                    description = "换个关键词试试，或清空搜索查看全部歌曲",
                    actionLabel = "清空搜索",
                    onAction = onClearSearch,
                )
            } else {
                EmptyState(
                    title = "音乐库还没有歌曲",
                    description = "去发现页导入一张专辑，就能按歌曲收听整段音频",
                )
            }
        }
        return
    }

    // 分组会打乱顺序，播放队列仍按 VM 的原始 songs 顺序 → 用 id 映射回原下标
    val indexById = remember(songs) {
        songs.withIndex().associate { (index, song) -> song.track.id to index }
    }
    val sections = remember(songs) { LetterIndex.sections(songs) { song -> song.track.title } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showIndexBar = !isSearchActive
    val prefixItems = 1 // 顶部「全部歌曲 / 播放全部歌曲」行
    // 索引栏点击 → 滚动到分组；remember 稳定引用，避免父级重组时反复创建
    val onSelectLetter = remember(sections, listState) {
        { label: String ->
            scope.launch { listState.animateScrollToItem(sections.scrollTargetFor(label, prefixItems)) }
            Unit
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = Spacing.lg),
        ) {
            item(key = "songsHeader") {
                val extras = LocalBiliExtras.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = com.wonderlandkid.biliaudio.ui.theme.BiliLayout.pageHorizontal,
                            end = com.wonderlandkid.biliaudio.ui.theme.BiliLayout.pageHorizontal,
                            top = Spacing.lg,
                            bottom = Spacing.sm,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Overline(text = "ALL TRACKS")
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = if (isSearchActive) "搜索结果" else "全部歌曲",
                            style = BiliType.sectionTitle,
                            color = extras.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextAction(label = "播放全部", onClick = onPlayAll, color = extras.accent)
                }
            }
            sections.forEach { section ->
                stickyHeader(
                    key = "songs_letter_${section.label}",
                    contentType = "letterHeader",
                ) {
                    LetterHeader(label = section.label, count = section.items.size)
                }
                itemsIndexed(
                    items = section.items,
                    key = { _, song -> song.track.id },
                    contentType = { _, _ -> "song" },
                ) { _, song ->
                    SongRow(
                        song = song,
                        onClick = { onPlaySong(indexById[song.track.id] ?: 0) },
                        isCurrent = song.track.id == currentTrackId,
                        isPlaying = isPlaying,
                    )
                }
            }
        }
        if (showIndexBar) {
            AlphabetIndexBar(
                labels = LetterIndex.ALL_LABELS,
                onSelect = onSelectLetter,
                // 在索引栏内部读取首位可见下标 → 只在索引栏内部重组
                activeLabelProvider = { sections.labelAt(listState.firstVisibleItemIndex, prefixItems) },
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(top = Spacing.sm, bottom = Spacing.lg),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 专辑 Tab
// ---------------------------------------------------------------------------

@Composable
private fun AlbumsTab(
    albums: List<Album>,
    isSearchActive: Boolean,
    query: String,
    onOpenAlbum: (Long) -> Unit,
    onClearSearch: () -> Unit,
) {
    if (albums.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (isSearchActive) {
                EmptyState(
                    title = "没有找到「$query」相关的专辑",
                    description = "换个关键词试试，或清空搜索查看全部专辑",
                    actionLabel = "清空搜索",
                    onAction = onClearSearch,
                )
            } else {
                EmptyState(
                    title = "音乐库还没有专辑",
                    description = "去发现页导入一张 B 站专辑吧",
                )
            }
        }
        return
    }

    val sections = remember(albums) { LetterIndex.sections(albums) { album -> album.title } }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val showIndexBar = !isSearchActive
    val onSelectLetter = remember(sections, gridState) {
        { label: String ->
            scope.launch { gridState.animateScrollToItem(sections.scrollTargetFor(label)) }
            Unit
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.sm,
                top = Spacing.md,
                bottom = Spacing.lg,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            sections.forEach { section ->
                item(
                    key = "albums_letter_${section.label}",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "letterHeader",
                ) {
                    LetterHeader(
                        label = section.label,
                        count = section.items.size,
                        horizontalPadding = 0.dp,
                    )
                }
                gridItems(
                    items = section.items,
                    key = { album -> album.id },
                    contentType = { "album" },
                ) { album ->
                    AlbumCard(
                        album = album,
                        onClick = { onOpenAlbum(album.id) },
                    )
                }
            }
        }
        if (showIndexBar) {
            AlphabetIndexBar(
                labels = LetterIndex.ALL_LABELS,
                onSelect = onSelectLetter,
                activeLabelProvider = { sections.labelAt(gridState.firstVisibleItemIndex) },
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(top = Spacing.sm, bottom = Spacing.lg),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 艺术家 Tab
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistsTab(
    artists: List<ArtistEntry>,
    isSearchActive: Boolean,
    query: String,
    onOpenArtist: (String) -> Unit,
    onClearSearch: () -> Unit,
) {
    if (artists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (isSearchActive) {
                EmptyState(
                    title = "没有找到「$query」相关的艺术家",
                    description = "换个关键词试试，或清空搜索查看全部艺术家",
                    actionLabel = "清空搜索",
                    onAction = onClearSearch,
                )
            } else {
                EmptyState(
                    title = "还没有艺术家",
                    description = "导入专辑后，这里会按专辑艺术家自动聚合",
                )
            }
        }
        return
    }

    val sections = remember(artists) { LetterIndex.sections(artists) { artist -> artist.name } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showIndexBar = !isSearchActive
    val onSelectLetter = remember(sections, listState) {
        { label: String ->
            scope.launch { listState.animateScrollToItem(sections.scrollTargetFor(label)) }
            Unit
        }
    }

    Row(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = Spacing.lg),
        ) {
            sections.forEach { section ->
                stickyHeader(
                    key = "artists_letter_${section.label}",
                    contentType = "letterHeader",
                ) {
                    LetterHeader(label = section.label, count = section.items.size)
                }
                items(
                    items = section.items,
                    key = { artist -> artist.name },
                    contentType = { "artist" },
                ) { artist ->
                    ArtistRow(artist = artist, onClick = { onOpenArtist(artist.name) })
                }
            }
        }
        if (showIndexBar) {
            AlphabetIndexBar(
                labels = LetterIndex.ALL_LABELS,
                onSelect = onSelectLetter,
                activeLabelProvider = { sections.labelAt(listState.firstVisibleItemIndex) },
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(top = Spacing.sm, bottom = Spacing.lg),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 共用小件
// ---------------------------------------------------------------------------

/** 字母分组标题（sticky header）：主色字母 + 数量。 */
@Composable
private fun LetterHeader(
    label: String,
    count: Int,
    horizontalPadding: Dp = Spacing.lg,
) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = Spacing.md, bottom = Spacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Overline(text = label, color = extras.accent)
            Spacer(Modifier.width(Spacing.sm))
            Text(
                text = "$count",
                style = BiliType.trackIndex,
                color = extras.textTertiary,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Hairline()
    }
}

/** 艺术家行：封面取该艺术家第一张专辑，副标题「N 张专辑 · M 首歌曲」。 */
@Composable
private fun ArtistRow(
    artist: ArtistEntry,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AlbumArtwork(
            url = artist.firstAlbum.coverModel(),
            modifier = Modifier.size(44.dp),
            cornerRadius = 4.dp,
            elevation = com.wonderlandkid.biliaudio.ui.theme.BiliElevation.control,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalBiliExtras.current.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = LocalBiliExtras.current.textTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}


/**
 * 音乐库三分栏的编辑式切换：文字 + 数量 + 下划线指示（不用 M3 PrimaryTabRow）。
 */
@Composable
private fun EditorialLibraryTabs(
    selected: LibraryTab,
    counts: List<Int>,
    onSelectTab: (LibraryTab) -> Unit,
) {
    val extras = LocalBiliExtras.current
    val labels = listOf("歌曲", "专辑", "艺术家")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm)
            .padding(horizontal = com.wonderlandkid.biliaudio.ui.theme.BiliLayout.pageHorizontal),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LibraryTab.entries.forEachIndexed { index, tab ->
            val isSelected = selected == tab
            val tint by animateColorAsState(
                targetValue = if (isSelected) extras.accent else extras.textTertiary,
                animationSpec = tween(durationMillis = 200),
                label = "libraryTabTint$index",
            )
            val indicatorWidth by animateDpAsState(
                targetValue = if (isSelected) 20.dp else 0.dp,
                animationSpec = BiliMotion.settleSpring(),
                label = "libraryTabIndicator$index",
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelectTab(tab) }
                    .padding(vertical = Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = labels[index],
                    style = MaterialTheme.typography.titleSmall,
                    color = tint,
                )
                Text(
                    text = counts[index].toString(),
                    style = BiliType.trackIndex,
                    color = if (isSelected) extras.accent.copy(alpha = 0.7f) else extras.textTertiary,
                )
                Spacer(Modifier.height(Spacing.xs))
                Box(
                    modifier = Modifier
                        .width(indicatorWidth)
                        .height(2.dp)
                        .background(extras.accent, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}
