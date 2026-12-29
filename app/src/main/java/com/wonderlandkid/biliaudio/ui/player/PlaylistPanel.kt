package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
        items(queue.size, key = { queue[it].itemId }, contentType = { "track" }) { index ->
            val entry = queue[index]
            TrackRow(
                title = entry.track.title,
                subtitle = entry.subtitle,
                durationMs = entry.durationMs,
                onClick = { onSelectQueueIndex(index) },
                index = index,
                isCurrent = index == currentIndex,
                isPlaying = isPlaying,
            )
        }
    }
}

internal val QueueEntry.subtitle: String
    get() = listOf(artist, albumTitle).filter { it.isNotBlank() }.joinToString(" · ")
