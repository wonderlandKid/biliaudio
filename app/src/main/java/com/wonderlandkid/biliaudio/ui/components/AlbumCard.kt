package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 网格/列表通用的专辑单元（v0.29.0 编辑式）。
 *
 * 封面悬空在页面上（无卡片容器），下方是「发行物」式双行文字：
 * 标题使用衬线；艺术家使用低对比小字。封面自带投影/高光边。
 */
@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArtist: Boolean = true,
) {
    val extras = com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(bottom = Spacing.xs),
    ) {
        AlbumArtwork(
            url = album.coverModel(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 4.dp,
            elevation = com.wonderlandkid.biliaudio.ui.theme.BiliElevation.artwork,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            color = extras.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showArtist) {
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 横向滚动专辑行（最近播放/推荐）。 */
@Composable
fun AlbumShelf(
    albums: List<Album>,
    onAlbumClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(modifier = modifier) {
        if (title != null) {
            SectionHeader(title = title, actionLabel = actionLabel, onAction = onAction)
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = PaddingValues(horizontal = Spacing.lg),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    onClick = { onAlbumClick(album.id) },
                    modifier = Modifier.width(140.dp),
                )
            }
        }
    }
}

/** 小尺寸横向专辑条目（最近播放卡片内使用）。 */
@Composable
fun AlbumCompactRow(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
) {
    val extras = com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.xs),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AlbumArtwork(
            url = album.coverModel(),
            modifier = Modifier.size(44.dp),
            cornerRadius = 4.dp,
            elevation = 8.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (rank != null) {
            Text(
                text = (rank + 1).toString().padStart(2, '0'),
                style = com.wonderlandkid.biliaudio.ui.theme.BiliType.trackIndex,
                color = extras.textTertiary,
            )
        }
    }
}
