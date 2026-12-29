package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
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
        groupedTracks(blocks, expanded, currentIndex, isPlaying) { index, number ->
            val entry = queue[index]
            val subtitle = listOfNotNull(entry.artist, entry.albumTitle.takeIf { entry.groupId == null })
                .filter { it.isNotBlank() }.joinToString(" · ")
            TrackRow(
                title = entry.track.title,
                subtitle = subtitle,
                durationMs = entry.durationMs,
                onClick = { onSelectQueueIndex(index) },
                index = number,
                isCurrent = index == currentIndex,
                isPlaying = isPlaying,
            )
        }
    }
}

// 歌单默认展开所有专辑。播放队列平铺单专辑，混排时只自动展开正在播放的组。
internal fun LazyListScope.groupedTracks(
    blocks: List<QueueBlock>,
    expanded: MutableMap<String, Boolean>,
    currentIndex: Int? = null,
    isPlaying: Boolean = false,
    track: @Composable (index: Int, number: Int) -> Unit,
) {
    for (block in blocks) {
        val grouped = block.isGroup && (currentIndex == null || blocks.size > 1)
        if (grouped) {
            val activeOffset = currentIndex?.minus(block.start)?.takeIf { it in block.entries.indices }
            val open = expanded[block.key] ?: (currentIndex == null || activeOffset != null)
            item(key = block.key, contentType = "albumHeader") {
                val first = block.entries.first()
                val count = "${block.entries.size} 首"
                val subtitle = when {
                    currentIndex == null -> "${first.artist} · $count"
                    activeOffset == null -> count
                    open -> "第 ${activeOffset + 1} 首 / 共 $count"
                    else -> block.entries[activeOffset].track.title
                }
                AlbumHeader(first, subtitle, open, activeOffset != null, isPlaying) { expanded[block.key] = !open }
            }
            if (!open) continue
        }
        items(block.entries.size, key = { block.entries[it].itemId }, contentType = { "track" }) { offset ->
            val index = block.start + offset
            if (grouped) AlbumTrack(offset == block.entries.lastIndex && block !== blocks.last()) {
                track(index, offset)
            } else track(index, if (block.isGroup) offset else index)
        }
    }
}

// 分隔留在末曲所在行，避免新增列表项改变定位和拖拽索引。
@Composable
internal fun AlbumTrack(showBoundary: Boolean, content: @Composable () -> Unit) {
    Column {
        Box(Modifier.padding(start = Spacing.xl)) { content() }
        if (showBoundary) HorizontalDivider(
            Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        )
    }
}

@Composable
internal fun AlbumHeader(
    album: QueueEntry, subtitle: String, open: Boolean, active: Boolean, playing: Boolean, toggle: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().then(if (toggle != null) Modifier.clickable(onClick = toggle) else Modifier)
            .semantics { stateDescription = if (open) "已展开" else "已收拢" }
            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(album.coverModel(), Modifier.size(BiliLayout.listCoverSize), cornerRadius = BiliLayout.listCoverCorner)
        Column(Modifier.weight(1f).padding(horizontal = Spacing.sm)) {
            Text(
                album.albumTitle.ifBlank { "专辑" }, style = MaterialTheme.typography.titleMedium,
                color = if (active) colors.primary else colors.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (active && !open) {
            PlayingIndicator(playing)
            Spacer(Modifier.width(Spacing.sm))
        }
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "收起" else "展开")
    }
}
