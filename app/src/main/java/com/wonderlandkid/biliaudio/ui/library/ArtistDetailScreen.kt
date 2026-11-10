package com.wonderlandkid.biliaudio.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumArtwork
import com.wonderlandkid.biliaudio.ui.components.AmbientBackdrop
import com.wonderlandkid.biliaudio.ui.components.EditorialSectionHeader
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.Hairline
import com.wonderlandkid.biliaudio.ui.components.ListBottomSpacer
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.MetaLine
import com.wonderlandkid.biliaudio.ui.components.Overline
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.rememberArtworkAmbient
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

/**
 * 艺术家详情页（v0.29.0 编辑式/空间感重设计）。
 *
 * 版式（Editorial）：
 * - 页面背景是该艺术家第一张专辑封面的氛围（[AmbientBackdrop]：模糊延展 + 取色光斑，
 *   而不是把封面当成一张大卡片头像）；
 * - masthead：`ARTIST / 艺术家` overline + 巨大衬线艺术家名 + `N 张专辑 · N 首歌曲` 元信息；
 * - 专辑区：编辑式横向封面墙（148dp 封面悬空，无卡片容器，下方双行 caption）；
 * - 歌曲区：编辑式曲目列表（序号 / 均衡器 + 标题 + 专辑 · 时长，行间 hairline）。
 *
 * 行为保持不变（不删功能）：
 * - 专辑点击 → [onOpenAlbum]；
 * - 歌曲点击 → [ArtistDetailViewModel.playSong]（队列 = 该曲所属专辑分曲）；
 * - 加载中 / 没有找到艺术家 → [LoadingBox] / [EmptyState]。
 */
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

    // 空间层：用第一张专辑封面给整个页面提供取色氛围（Loading/Empty 时回退到主题中性色）。
    val backdropCover = state.firstAlbum?.coverModel()
    val ambient = rememberArtworkAmbient(backdropCover)

    Box(modifier = modifier.fillMaxSize()) {
        AmbientBackdrop(
            ambient = ambient,
            coverModel = backdropCover,
            modifier = Modifier.fillMaxSize(),
        )
        BiliDetailScaffold(onBack = onBack) { innerPadding ->
            when {
                state.isLoading -> LoadingBox(modifier = Modifier.padding(innerPadding))
                state.albums.isEmpty() -> EmptyState(
                    title = "没有找到艺术家",
                    description = "该艺术家的专辑可能已被删除",
                    modifier = Modifier.padding(innerPadding),
                    actionLabel = "返回",
                    onAction = onBack,
                )

                else -> ArtistDetailContent(
                    state = state,
                    onOpenAlbum = onOpenAlbum,
                    onPlaySong = viewModel::playSong,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}

@Composable
private fun ArtistDetailContent(
    state: ArtistDetailUiState,
    onOpenAlbum: (Long) -> Unit,
    onPlaySong: (TrackWithAlbum) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 0.dp),
    ) {
        item(key = "masthead") { ArtistMasthead(state = state) }
        item(key = "mastheadHairline") {
            Hairline(modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal))
        }
        item(key = "albumsHeader") {
            EditorialSectionHeader(
                overline = "ALBUMS",
                title = "专辑",
                subtitle = "${state.albums.size} 张",
            )
        }
        item(key = "albumsShelf") {
            ArtistAlbumShelf(albums = state.albums, onOpenAlbum = onOpenAlbum)
        }
        item(key = "tracksHeader") {
            EditorialSectionHeader(
                overline = "TRACKS",
                title = "歌曲",
                subtitle = "${state.songs.size} 首",
            )
        }
        if (state.songs.isEmpty()) {
            item(key = "tracksEmpty") {
                EmptyState(
                    title = "还没有歌曲",
                    description = "该艺术家的专辑尚未分割或暂无可播放曲目",
                )
            }
        } else {
            itemsIndexed(
                items = state.songs,
                key = { _, song -> song.track.id },
                contentType = { _, _ -> "artistTrack" },
            ) { index, song ->
                TrackRow(
                    title = song.track.title,
                    subtitle = "${song.album.title} · ${TimeUtils.formatDuration(song.track.durationMs)}",
                    durationMs = null,
                    onClick = { onPlaySong(song) },
                    index = index,
                    isCurrent = song.track.id == state.currentTrackId,
                    isPlaying = state.isPlaying,
                )
            }
        }
        item(key = "bottomSpace") {
            ListBottomSpacer(extra = BiliLayout.pageBottom.value.toInt())
        }
    }
}

/**
 * 编辑式 masthead：装饰性英文 overline + 巨大衬线艺术家名 + 统计元信息。
 * 不使用圆形头像卡片：页面的视觉身份来自背景氛围与排版本身。
 */
@Composable
private fun ArtistMasthead(state: ArtistDetailUiState) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = BiliLayout.pageHorizontal,
                end = BiliLayout.pageHorizontal,
                top = Spacing.lg,
                bottom = Spacing.xxl,
            ),
    ) {
        Overline(text = "ARTIST / 艺术家")
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = state.artistName,
            style = MaterialTheme.typography.displaySmall,
            color = extras.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.md))
        MetaLine(
            parts = listOf(
                "${state.albums.size} 张专辑",
                "${state.songs.size} 首歌曲",
            ),
        )
    }
}

/**
 * 编辑式横向封面墙：封面直接悬空在页面背景上（自带真实投影 + 高光边），
 * 下方是两行「出版物」式 caption（专辑名 + 时长），不使用卡片容器。
 */
@Composable
private fun ArtistAlbumShelf(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
) {
    val extras = LocalBiliExtras.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = BiliLayout.pageHorizontal),
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        items(
            items = albums,
            key = { album -> album.id },
            contentType = { "artistAlbum" },
        ) { album ->
            Column(
                modifier = Modifier
                    .width(BiliLayout.shelfArtwork)
                    .clickable(onClick = { onOpenAlbum(album.id) }),
            ) {
                AlbumArtwork(
                    url = album.coverModel(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                    cornerRadius = 4.dp,
                    elevation = BiliElevation.artwork,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = extras.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = TimeUtils.formatDuration(album.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
