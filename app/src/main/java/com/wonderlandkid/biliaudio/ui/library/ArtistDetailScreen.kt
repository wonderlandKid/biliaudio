package com.wonderlandkid.biliaudio.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumCard
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import com.wonderlandkid.biliaudio.ui.components.SongSelection
import com.wonderlandkid.biliaudio.ui.components.SectionHeader
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

/**
 * 艺术家详情页：头部封面（第一张专辑）+ 名称 + 统计；内容为该艺术家的专辑与歌曲。
 *
 * - 专辑点击 → [onOpenAlbum]（跳专辑详情）；
 * - 歌曲点击 → [PlaybackController.playTrack]（队列 = 该曲所属专辑分曲）。
 *
 * 说明：本页是全屏页，系统栏 inset 与外层 AppNavHost 的 Scaffold `innerPadding` 约定一致，
 * 页内 TopAppBar 不再重复加 inset。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    /** 艺术家名（来自音乐库「艺术家」Tab） */
    artistName: String,
    /** 顶部返回 */
    onBack: () -> Unit,
    /** 点击专辑（跳专辑详情） */
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistDetailViewModel = appViewModel { container ->
        ArtistDetailViewModel(
            artistName = artistName,
            albumRepository = container.albumRepository,
            playbackController = container.playbackController,
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var songsExpanded by rememberSaveable(artistName) { mutableStateOf(false) }
    val selection = remember { SongSelection() }
    var actionAlbum by remember { mutableStateOf<Album?>(null) }

    BiliDetailScaffold(
        onBack = onBack,
        modifier = modifier,
    ) { innerPadding ->
        when {
            state.isLoading -> LoadingBox(modifier = Modifier.padding(innerPadding))
            state.albums.isEmpty() -> EmptyState(
                title = "没有找到艺术家",
                description = "该艺术家的专辑可能已被删除",
                modifier = Modifier.padding(innerPadding),
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> Column(Modifier.padding(innerPadding)) {
                selection.Toolbar()
                ArtistDetailContent(
                    state = state,
                    songsExpanded = songsExpanded,
                    onToggleSongs = { songsExpanded = !songsExpanded },
                    onPlayAlbums = viewModel::playAlbums,
                    onPlayRandom = viewModel::playRandomSongs,
                    onOpenAlbum = onOpenAlbum,
                    onPlaySong = viewModel::playSong,
                    selection = selection,
                    onAlbumLongClick = { selection.clear(); actionAlbum = it },
                )
            }
        }
    }
    actionAlbum?.let { album ->
        MusicActions(album = album, onDismiss = { actionAlbum = null })
    }
}

@Composable
private fun ArtistDetailContent(
    onPlayAlbums: () -> Unit,
    state: ArtistDetailUiState,
    songsExpanded: Boolean,
    onToggleSongs: () -> Unit,
    onPlayRandom: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onPlaySong: (TrackWithAlbum) -> Unit,
    selection: SongSelection,
    onAlbumLongClick: (Album) -> Unit,
    modifier: Modifier = Modifier,
) {
    val albumRows = state.albums.chunked(2)
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = BiliLayout.pageBottom),
    ) {
        item(key = "hero") { ArtistHero(state = state) }
        item(key = "albumsHeader") {
            SectionHeader(title = "专辑", subtitle = "${state.albums.size} 张", actionLabel = "播放全部专辑", onAction = onPlayAlbums)
        }
        items(
            items = albumRows,
            key = { row -> "artistAlbumRow_${row.first().id}" },
            contentType = { "albumRow" },
        ) { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                row.forEach { album ->
                    AlbumCard(
                        album = album,
                        onClick = { onOpenAlbum(album.id) },
                        modifier = Modifier.weight(1f),
                        onLongClick = { onAlbumLongClick(album) },
                    )
                }
                if (row.size < 2) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        item(key = "songsHeader") {
            ArtistSongsHeader(
                count = state.songs.size,
                expanded = songsExpanded,
                onToggle = onToggleSongs,
                onShuffle = onPlayRandom,
            )
        }
        if (songsExpanded) {
            if (state.songs.isEmpty()) {
                item(key = "songsEmpty") {
                    EmptyState(
                        title = "还没有歌曲",
                        description = "该艺术家的专辑尚未分割或暂无可播放曲目",
                    )
                }
            } else {
                itemsIndexed(
                    items = state.songs,
                    key = { _, song -> song.track.id },
                    contentType = { _, _ -> "song" },
                ) { _, song ->
                    TrackRow(
                        title = song.track.title,
                        subtitle = "${song.album.title} · ${TimeUtils.formatDuration(song.track.durationMs)}",
                        durationMs = null,
                        onClick = { if (selection.active) selection.toggle(song) else onPlaySong(song) },
                        isCurrent = song.track.id == state.currentTrackId,
                        isPlaying = state.isPlaying,
                        leading = {
                            CoverImage(
                                url = song.album.coverModel(),
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 12.dp,
                            )
                        },
                        onLongClick = { selection.toggle(song) },
                        selected = selection.checked(song.track.uid),
                    )
                }
            }
        }
        item(key = "bottomSpace") { Spacer(Modifier.height(Spacing.xl)) }
    }
}

/** 歌曲区块头：标题行可展开/收起，右侧独立随机播放。 */
@Composable
private fun ArtistSongsHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onShuffle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    onClickLabel = if (expanded) "收起歌曲" else "展开歌曲",
                    onClick = onToggle,
                )
                .padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "歌曲",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$count 首 · ${if (expanded) "已展开" else "已折叠"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onShuffle, enabled = count > 0) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(Spacing.xs))
            Text("随机播放")
        }
    }
}

/** 头部：第一张专辑封面 + 艺术家名 + 统计。 */
@Composable
private fun ArtistHero(state: ArtistDetailUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xxl, vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverImage(
            url = state.firstAlbum?.coverModel(),
            modifier = Modifier
                .fillMaxWidth(0.38f)
                .aspectRatio(1f),
            // 圆形头像效果：圆角取宽度一半
            cornerRadius = 999.dp,
        )
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = state.artistName,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = state.subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
