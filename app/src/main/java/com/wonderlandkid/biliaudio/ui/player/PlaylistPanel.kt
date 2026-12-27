package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.PlayingIndicator
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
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
    val blocks = remember(queue) { queue.toBlocks() }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    LazyColumn(state = listState, modifier = modifier) {
        blocks.forEach { block ->
            val groupId = block.groupId
            val active = currentIndex in block.start until block.start + block.entries.size
            val open = expanded[block.key] ?: active
            if (groupId != null && blocks.size > 1) {
                val first = block.entries.first()
                item(key = block.key, contentType = "queueGroup") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded[block.key] = !open }
                            .semantics { stateDescription = if (open) "已展开" else "已收拢" }
                            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(
                            url = first.coverModel(),
                            modifier = Modifier.size(48.dp),
                            cornerRadius = BiliLayout.listCoverCorner,
                        )
                        Column(Modifier.weight(1f).padding(horizontal = Spacing.sm)) {
                            Text(
                                text = first.albumTitle.ifBlank { "专辑" },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (active && !open) {
                                    queue[currentIndex].track.title
                                } else if (active) {
                                    "第 ${currentIndex - block.start + 1} 首 / 共 ${block.entries.size} 首"
                                } else {
                                    "${block.entries.size} 首"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (active && !open) PlayingIndicator(isPlaying)
                        Icon(
                            imageVector = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (open) "收起" else "展开",
                        )
                    }
                }
                if (!open) return@forEach
            }
            items(block.entries.size, key = { block.entries[it].itemId }, contentType = { "queueTrack" }) { offset ->
                val entry = block.entries[offset]
                val index = block.start + offset
                TrackRow(
                    title = entry.track.title,
                    subtitle = buildString {
                        if (entry.artist.isNotBlank()) append(entry.artist)
                        if (!block.isGroup && entry.albumTitle.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(entry.albumTitle)
                        }
                    },
                    durationMs = entry.durationMs,
                    onClick = { onSelectQueueIndex(index) },
                    index = if (block.isGroup) offset else index,
                    isCurrent = index == currentIndex,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}
