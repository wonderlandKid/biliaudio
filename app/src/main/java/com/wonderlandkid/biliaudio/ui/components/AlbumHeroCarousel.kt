package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.snapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.player.AlbumPick
import com.wonderlandkid.biliaudio.ui.layers.CoverGlowBackground
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.rememberAlbumCoverAppearance
import com.wonderlandkid.biliaudio.util.TimeUtils

private const val RECENT_ITEM_WIDTH_FRACTION = 0.72f
private const val RECOMMENDATION_ITEM_WIDTH_FRACTION = 0.93f

/** 最近播放横栏，每张专辑吸附到页面左侧留白处。 */
@Composable
fun AlbumHeroCarousel(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return
    SnapCarouselRow(
        itemCount = albums.size,
        keyAt = { albums[it].id },
        modifier = modifier,
        itemWidthFraction = RECENT_ITEM_WIDTH_FRACTION,
        startPadding = BiliLayout.pageHorizontal,
    ) { index ->
        val album = albums[index]
        AlbumCard(
            album = album,
            onClick = { onOpenAlbum(album.id) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 今日推荐横栏：静态封面取色卡 + 独立播放按钮。 */
@Composable
fun RecommendationCarousel(
    items: List<AlbumPick>,
    onOpenAlbum: (Long) -> Unit,
    onPlayAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    SnapCarouselRow(
        itemCount = items.size,
        keyAt = { items[it].album.id },
        modifier = modifier,
        itemWidthFraction = RECOMMENDATION_ITEM_WIDTH_FRACTION,
        // 外层 BiliSection 已提供页面左右留白，这里不再叠加起始 padding。
        startPadding = 0.dp,
    ) { index ->
        val item = items[index]
        RecommendationCard(
            album = item.album,
            reason = item.reason,
            onOpen = { onOpenAlbum(item.album.id) },
            onPlay = { onPlayAlbum(item.album.id) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SnapCarouselRow(
    itemCount: Int,
    keyAt: (Int) -> Any,
    modifier: Modifier = Modifier,
    itemWidthFraction: Float,
    startPadding: Dp,
    itemContent: @Composable (Int) -> Unit,
) {
    if (itemCount <= 0) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val itemWidth = if (itemCount == 1 && startPadding == 0.dp) maxWidth else maxWidth * itemWidthFraction
        // 尾部留白让最后一张也能停在同一条左基准线上。
        val endPadding = (maxWidth - itemWidth - startPadding).coerceAtLeast(0.dp)
        val listState = rememberLazyListState()

        // 列表仍在吸附时首次按下只会中断滚动。保留原生惯性，尽早结束肉眼难辨的尾段。
        val decay = rememberSplineBasedDecay<Float>()
        val density = LocalDensity.current
        val fling = remember(listState, decay, density) {
            snapFlingBehavior(
                snapLayoutInfoProvider = SnapLayoutInfoProvider(listState),
                decayAnimationSpec = decay,
                snapAnimationSpec = BiliMotion.recentAlbumSnap(with(density) { 2.dp.toPx() }),
            )
        }

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = startPadding, end = endPadding),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            flingBehavior = fling,
        ) {
            items(count = itemCount, key = keyAt, contentType = { "album_carousel_item" }) { index ->
                Box(Modifier.width(itemWidth)) { itemContent(index) }
            }
        }
    }
}

@Composable
private fun RecommendationCard(
    album: Album,
    reason: String,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cover = rememberAlbumCoverAppearance(album.coverModel())
    Surface(
        onClick = onOpen,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Box {
            // 复用封面取色但固定相位保持静态；动态流光只留给播放器。
            CoverGlowBackground(
                cover = cover,
                opacity = 1f,
                modifier = Modifier.matchParentSize(),
            )
            Row(
                Modifier.fillMaxWidth().padding(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                CoverImage(album.coverModel(), Modifier.size(80.dp), cornerRadius = BiliLayout.listCoverCorner)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(album.title, style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${album.artist} · ${TimeUtils.formatHumanDuration(album.durationMs)}",
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(reason, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                FilledIconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "播放《${album.title}》")
                }
            }
        }
    }
}
