package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.snapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.wonderlandkid.biliaudio.data.model.Album
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 最近播放横栏，每张专辑吸附到页面左侧留白处。 */
@Composable
fun AlbumHeroCarousel(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val itemWidth = (maxWidth * 0.58f).coerceAtMost(280.dp)
        // 尾部留白让最后一张也能停在同一条左基准线上。
        val endPadding = (maxWidth - itemWidth - BiliLayout.pageHorizontal).coerceAtLeast(0.dp)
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
            contentPadding = PaddingValues(
                start = BiliLayout.pageHorizontal,
                end = endPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            flingBehavior = fling,
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    onClick = { onOpenAlbum(album.id) },
                    modifier = Modifier.width(itemWidth),
                )
            }
        }
    }
}
