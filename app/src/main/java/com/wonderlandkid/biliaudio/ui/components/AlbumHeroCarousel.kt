package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wonderlandkid.biliaudio.data.model.Album
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 发现页「最近播放」hero 横滑组件（v0.67.0）。
 *
 * 卡宽按屏宽 72% 换算 + **左右对称留白**（所以首张就居中、两侧露出邻居边缘），
 * 再用 snap fling 做按卡吸附。没用 `HorizontalCenteredHeroCarousel`：
 * 它在 1–2 张数据下会被摊成等宽列、边缘卡片还会被裁（v0.66.0 实测）。
 */
@Composable
fun AlbumHeroCarousel(
    albums: List<Album>,
    onOpenAlbum: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val itemWidth = maxWidth * 0.72f
        // v0.68.0：静止位置改为「左边界与页面统一留白对齐」（原来居中，用户反馈偏右、和下面区块不齐）。
        // 尾部留白让最后一张也能停在同一条左基准线上。
        val endPadding = (maxWidth - itemWidth - BiliLayout.pageHorizontal).coerceAtLeast(0.dp)
        val listState = rememberLazyListState()

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = BiliLayout.pageHorizontal,
                end = endPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            flingBehavior = rememberSnapFlingBehavior(listState),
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
