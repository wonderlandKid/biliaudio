package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@Composable
internal fun PlaylistPanel(
    listState: LazyListState,
    queue: List<QueueEntry>,
    currentIndex: Int,
    isPlaying: Boolean,
    onSelectQueueIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    if (queue.isEmpty()) {
        Text(
            text = "当前队列为空",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xxl),
        )
        return
    }
    LazyColumn(state = listState, modifier = modifier) {
        itemsIndexed(
            items = queue,
            key = { _, entry -> entry.track.id },
            contentType = { _, _ -> "queueTrack" },
        ) { index, entry ->
            TrackRow(
                title = entry.track.title,
                subtitle = buildString {
                    if (entry.artist.isNotBlank()) append(entry.artist)
                    if (entry.albumTitle.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(entry.albumTitle)
                    }
                },
                durationMs = entry.durationMs,
                onClick = { onSelectQueueIndex(index) },
                index = index,
                isCurrent = index == currentIndex,
                isPlaying = isPlaying,
            )
        }
        if (footer != null) item(key = "album_relay", contentType = "relay") { footer() }
    }
}
