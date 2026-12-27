package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
    onMove: ((Long, Int) -> Unit)?,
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
    val expanded = remember { mutableStateMapOf<Long, Boolean>() }
    val blocks = remember(queue, onMove != null) {
        buildList {
            var start = 0
            while (start < queue.size) {
                val size = queue[start].completeAlbumSize
                val group = size > 0 && (onMove != null || size > 1)
                add(start to if (group) size else 0)
                start += size.coerceAtLeast(1)
            }
        }
    }
    LazyColumn(state = listState, modifier = modifier) {
        blocks.forEachIndexed { block, (start, size) ->
            val first = queue[start]
            val active = currentIndex in start until start + size
            if (size > 0) {
                val open = expanded[first.albumId] ?: active
                item(key = "album:${first.albumId}", contentType = "album") {
                    Row(
                        Modifier.fillMaxWidth().clickable { expanded[first.albumId] = !open }
                            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(first.coverModel(), Modifier.size(48.dp), cornerRadius = BiliLayout.listCoverCorner)
                        Column(Modifier.weight(1f).padding(horizontal = Spacing.sm)) {
                            Text(first.albumTitle, style = MaterialTheme.typography.titleMedium,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (active) "第 ${currentIndex - start + 1} 首 / 共 $size 首" else "$size 首",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (onMove != null && blocks.size > 1) {
                            IconButton({ onMove(first.albumId, -1) }, enabled = block > 0 && blocks[block - 1].second > 0) {
                                Icon(Icons.Rounded.ArrowUpward, "上移专辑")
                            }
                            IconButton({ onMove(first.albumId, 1) }, enabled = block < blocks.lastIndex && blocks[block + 1].second > 0) {
                                Icon(Icons.Rounded.ArrowDownward, "下移专辑")
                            }
                        }
                        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "收起" else "展开")
                    }
                }
                if (!open) return@forEachIndexed
            }
            items(size.coerceAtLeast(1), key = { queue[start + it].track.id }, contentType = { "queueTrack" }) { offset ->
                val index = start + offset
                val entry = queue[index]
                TrackRow(
                    title = entry.track.title,
                    subtitle = buildString {
                        if (entry.artist.isNotBlank()) append(entry.artist)
                        if (size == 0 && entry.albumTitle.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(entry.albumTitle)
                        }
                    },
                    durationMs = entry.durationMs,
                    onClick = { onSelectQueueIndex(index) },
                    index = if (size > 0) offset else index,
                    isCurrent = index == currentIndex,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}
