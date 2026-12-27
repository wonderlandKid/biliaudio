package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 网格/列表通用的专辑卡片。 */
@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    coverOnly: Boolean = false,
) {
    Column(
        modifier = modifier
            .combinedClickable(
                onClickLabel = "打开专辑",
                onLongClickLabel = if (onLongClick != null) "专辑操作" else null,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .then(if (coverOnly) Modifier.semantics { contentDescription = "${album.title}，${album.artist}" }
                  else Modifier.padding(bottom = Spacing.xs)),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            CoverImage(
                url = album.coverModel(),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = if (coverOnly) Spacing.xs else 16.dp,
            )
            if (isCurrent) PlayingIndicator(isPlaying)
        }
        if (!coverOnly) {
            Spacer(Modifier.height(Spacing.sm))
            Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                overflow = TextOverflow.Ellipsis)
            Text(album.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
        }
    }
}
