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
        val sidePadding = (maxWidth - itemWidth) / 2
        val listState = rememberLazyListState()

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = sidePadding),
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
