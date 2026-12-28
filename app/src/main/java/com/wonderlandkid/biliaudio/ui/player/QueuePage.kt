package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.player.QueueSummary
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.PlayingIndicator
import com.wonderlandkid.biliaudio.ui.components.QueueTools
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@Composable
internal fun QueuePage(
    controller: PlaybackController,
    state: PlaybackState,
    positions: MutableMap<String, LazyListState>,
    modifier: Modifier,
) {
    val sessions by controller.sessions.collectAsStateWithLifecycle()
    val current = sessions.firstOrNull { it.active } ?: return
    val strip = rememberLazyListState()
    var removing by remember { mutableStateOf<String?>(null) }
    var editing by remember(current.key) { mutableStateOf(false) }
    LaunchedEffect(current.key, sessions.size) {
        positions.keys.retainAll(sessions.map { it.key }.toSet())
        val index = sessions.indexOf(current)
        if (strip.layoutInfo.visibleItemsInfo.none { it.index == index }) strip.scrollToItem(index)
    }
    Column(modifier) {
        LazyRow(
            state = strip,
            contentPadding = PaddingValues(horizontal = BiliLayout.pageHorizontal),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            items(sessions, key = { it.key }, contentType = { "session" }) { item ->
                SessionCover(item, { controller.switchSession(item.key) }, { removing = item.key })
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!current.isAlbum) {
                PlayingIndicator(state.isPlaying)
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
                )
                Text(
                    text = "${state.queue.size} 首",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconButton(onClick = { editing = !editing }) {
                Icon(
                    imageVector = if (editing) Icons.Rounded.Check else Icons.Rounded.Edit,
                    contentDescription = if (editing) "完成编辑" else "编辑队列",
                )
            }
            QueueTools(controller, state, current)
        }
        key(current.key) {
            val list = positions.getOrPut(current.key) {
                LazyListState(
                    if (state.queue.any { it.groupId?.isNotBlank() == true }) 0
                    else (state.currentIndex - 1).coerceAtLeast(0),
                )
            }
            if (editing) {
                EditableTracks(
                    entries = state.queue,
                    onChange = { updated -> controller.editQueue(state.queue, updated) },
                    currentIndex = state.currentIndex,
                    isPlaying = state.isPlaying,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            } else {
                PlaylistPanel(
                    listState = list,
                    queue = state.queue,
                    currentIndex = state.currentIndex,
                    isPlaying = state.isPlaying,
                    onSelectQueueIndex = { index ->
                        val live = controller.state.value
                        val entry = state.queue.getOrNull(index)
                        if (live.queueKey == current.key && state.queueKey == current.key &&
                            entry != null && live.queue.getOrNull(index)?.itemId == entry.itemId
                        ) controller.jumpToQueueIndex(index)
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
    sessions.firstOrNull { it.key == removing }?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("移除播放队列？") },
            text = { Text("将移除「${item.title}」及其播放进度，保留原有专辑、歌单和歌曲。") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    controller.removeSession(item.key)
                }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } },
        )
    }
}

/** 一至四张封面组合，只展示传入的队列内容。 */
@Composable
internal fun QueueCover(covers: List<QueueEntry>, modifier: Modifier = Modifier) {
    val shown = covers.take(4)
    Box(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant)) {
        val columns = when (shown.size) {
            0 -> return@Box
            1 -> listOf(shown)
            2 -> shown.chunked(1)
            3 -> listOf(shown.take(1), shown.drop(1))
            else -> listOf(listOf(shown[0], shown[2]), listOf(shown[1], shown[3]))
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            columns.forEach { covers ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    covers.forEach {
                        CoverImage(it.coverModel(), Modifier.fillMaxWidth().weight(1f), cornerRadius = 0.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionCover(item: QueueSummary, onSelect: () -> Unit, onRemove: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(64.dp).clip(shape)
            .combinedClickable(onClick = onSelect, onLongClick = onRemove, onLongClickLabel = "移除队列")
            .semantics {
                contentDescription = "${item.title}，${item.entry.track.title}"
                selected = item.active
                role = Role.Button
            }
            .then(if (item.active) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .padding(Spacing.xs),
    ) {
        QueueCover(item.covers, Modifier.fillMaxSize())
        if (!item.isAlbum) {
            Surface(Modifier.align(Alignment.BottomEnd), shape = MaterialTheme.shapes.small,
                color = colors.surfaceContainerHigh, contentColor = colors.onSurface) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(20.dp).padding(2.dp))
            }
        }
    }
}
