package com.wonderlandkid.biliaudio.ui.library

import com.wonderlandkid.biliaudio.ui.navigation.LocalMiniPlayerContentInset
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.player.TrackTrim
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.BiliContentTabs
import com.wonderlandkid.biliaudio.ui.components.AlbumCard
import com.wonderlandkid.biliaudio.ui.components.BiliPageHeader
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.PageContentTopPadding
import com.wonderlandkid.biliaudio.ui.components.SearchField
import com.wonderlandkid.biliaudio.ui.components.SongRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.entrance
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 音乐库页（v0.6.0 改版）：
 * - 三分类 Tab：歌曲 / 专辑 / 艺术家；
 * - 每个分类按「# / A..Z」字母排序（中文按拼音），右侧快速索引栏支持点击/拖动定位；
 *   列表不再渲染字母分隔标题，索引栏下标按「纯条目」计算；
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
    /** 由 AppNavHost 持有的三个 Tab 滚动位置，跨详情页返回时保持。 */
    songsListState: LazyListState = rememberLazyListState(),
    albumsGridState: LazyGridState = rememberLazyGridState(),
    artistsListState: LazyListState = rememberLazyListState(),
    viewModel: LibraryViewModel = appViewModel { container ->
        LibraryViewModel(container.albumRepository, container.playbackController)
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isApplyingTrackTrim by viewModel.isApplyingTrackTrim.collectAsStateWithLifecycle()
    var showLibraryTrim by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.trackTrimFeedback.collect { snackbarHostState.showSnackbar(it) }
    }
    Box(modifier = modifier.fillMaxSize().imePadding()) {
        LibraryContent(
            state = state,
            onQueryChange = viewModel::onQueryChange,
            onClearQuery = viewModel::clearQuery,
            onRetry = viewModel::retry,
            onSelectTab = viewModel::selectTab,
            onPlaySong = viewModel::playSong,
            onPlayAll = viewModel::playAllSongs,
            onOpenLibraryTrim = { showLibraryTrim = true },
            isApplyingTrackTrim = isApplyingTrackTrim,
            onOpenAlbum = onOpenAlbum,
            onOpenArtist = onOpenArtist,
            songsListState = songsListState,
            albumsGridState = albumsGridState,
            artistsListState = artistsListState,
        )
        BiliSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
            bottomInset = Spacing.lg + LocalMiniPlayerContentInset.current,
        )
    }
    if (showLibraryTrim) {
        LibraryTrackTrimDialog(
            onDismiss = { showLibraryTrim = false },
            onApply = { level ->
                showLibraryTrim = false
                viewModel.applyTrackTrimToLibrary(level)
            },
        )
    }
}

@Composable
private fun LibraryContent(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onRetry: () -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onPlaySong: (Int) -> Unit,
    onPlayAll: () -> Unit,
    onOpenLibraryTrim: () -> Unit,
    isApplyingTrackTrim: Boolean,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    songsListState: LazyListState,
    albumsGridState: LazyGridState,
    artistsListState: LazyListState,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = PageContentTopPadding),
        ) {
            BiliPageHeader(title = "音乐库") {
                if (state.tab == LibraryTab.ALBUMS) {
                    IconButton(onClick = onOpenLibraryTrim, enabled = !isApplyingTrackTrim) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "全库音量微调")
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            SearchField(
                query = state.query,
                onQueryChange = onQueryChange,
                modifier = Modifier.padding(horizontal = Spacing.lg),
                placeholder = "搜索歌曲、专辑、艺术家",
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        BiliContentTabs(
            labels = listOf("歌曲 ${state.songs.size}", "专辑 ${state.albums.size}", "艺术家 ${state.artists.size}"),
            selectedIndex = state.tab.ordinal,
            onSelect = { onSelectTab(LibraryTab.entries[it]) },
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
                    actionLabel = "重试",
                    onAction = onRetry,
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
                    listState = songsListState,
                )

                state.tab == LibraryTab.ALBUMS -> AlbumsTab(
                    albums = state.albums,
                    isSearchActive = state.isSearchActive,
                    query = state.query,
                    onOpenAlbum = onOpenAlbum,
                    onClearSearch = onClearQuery,
                    gridState = albumsGridState,
                )

                else -> ArtistsTab(
                    artists = state.artists,
                    isSearchActive = state.isSearchActive,
                    query = state.query,
                    onOpenArtist = onOpenArtist,
                    onClearSearch = onClearQuery,
                    listState = artistsListState,
                )
            }
        }
    }
}

@Composable
private fun LibraryTrackTrimDialog(onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    val slider = remember {
        val limit = TrackTrim.MaxLevel.toFloat()
        SliderState(value = 0f, steps = TrackTrim.MaxLevel * 2 - 1, trackRange = -limit..limit)
    }
    val gainLabel = TrackTrim.gainLabel(slider.value.roundToInt())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("全库音量微调") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("将覆盖全部现有曲目的音量微调，包括搜索结果之外的专辑。")
                Text(gainLabel, style = MaterialTheme.typography.titleMedium)
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    modifier = Modifier.semantics { stateDescription = gainLabel },
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(onClick = { onApply(slider.value.roundToInt()) }) { Text("应用到全部专辑") }
        },
    )
}

// ---------------------------------------------------------------------------
// 歌曲 Tab
// ---------------------------------------------------------------------------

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
    listState: LazyListState,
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
    val scope = rememberCoroutineScope()
    val showIndexBar = !isSearchActive
    val prefixItems = 1 // 顶部「全部歌曲 / 播放全部歌曲」行（列表无字母分隔标题，每组只占条目数）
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
            contentPadding = PaddingValues(bottom = Spacing.lg + LocalMiniPlayerContentInset.current),
        ) {
            item(key = "songsHeader") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isSearchActive) "搜索结果 ${songs.size} 首" else "全部歌曲 ${songs.size} 首",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onPlayAll) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("播放全部歌曲")
                    }
                }
            }
            sections.forEach { section ->
                items(
                    items = section.items,
                    key = { song -> song.track.id },
                    contentType = { "song" },
                ) { song ->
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
    gridState: LazyGridState,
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
                bottom = Spacing.lg + LocalMiniPlayerContentInset.current,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            sections.forEach { section ->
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

@Composable
private fun ArtistsTab(
    artists: List<ArtistEntry>,
    isSearchActive: Boolean,
    query: String,
    onOpenArtist: (String) -> Unit,
    onClearSearch: () -> Unit,
    listState: LazyListState,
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
            contentPadding = PaddingValues(bottom = Spacing.lg + LocalMiniPlayerContentInset.current),
        ) {
            sections.forEach { section ->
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

/** 艺术家行：封面取该艺术家第一张专辑，副标题「N 张专辑 · M 首歌曲」。 */
@Composable
private fun ArtistRow(
    artist: ArtistEntry,
    onClick: () -> Unit,
) {
    BiliNavigationRow(
        title = artist.name,
        subtitle = artist.subtitle,
        onClick = onClick,
        leading = {
            CoverImage(
                url = artist.firstAlbum.coverModel(),
                modifier = Modifier.size(BiliLayout.listCoverSize),
                cornerRadius = BiliLayout.listCoverCorner,
            )
        },
    )
}
