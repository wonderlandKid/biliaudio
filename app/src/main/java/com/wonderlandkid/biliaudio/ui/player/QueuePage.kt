package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.RelayMode
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.util.TimeUtils
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.QueueSummary
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.PlayingIndicator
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
        if (!current.isAlbum) Row(
            modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PlayingIndicator(state.isPlaying)
            Text(current.title, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${state.queue.size} 首", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        key(current.key) {
            val list = positions.getOrPut(current.key) { LazyListState((state.currentIndex - 1).coerceAtLeast(0)) }
            PlaylistPanel(list, state.queue, state.currentIndex, state.isPlaying, onSelectQueueIndex = { index ->
                val live = controller.state.value
                if (live.queueKey == current.key && state.queueKey == current.key &&
                    live.queue.getOrNull(index)?.track?.uid == state.queue.getOrNull(index)?.track?.uid
                ) controller.jumpToQueueIndex(index)
            }, footer = { RelayPreview() })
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

@Composable
private fun SessionCover(item: QueueSummary, onSelect: () -> Unit, onRemove: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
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
        CoverImage(item.entry.coverModel(), Modifier.fillMaxSize(), cornerRadius = BiliLayout.listCoverCorner)
        if (!item.isAlbum) {
            Surface(Modifier.align(Alignment.BottomEnd), shape = MaterialTheme.shapes.small,
                color = colors.surfaceContainerHigh) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, Modifier.size(20.dp).padding(2.dp))
            }
        }
    }
}

@Composable
private fun RelayPreview() {
    val relay = rememberAppContainer().playbackEngine.relay
    val next by relay.next.collectAsStateWithLifecycle()
    val options by relay.settings.collectAsStateWithLifecycle()
    val album = next ?: return
    Column(Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("接下来播放", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (options.mode != RelayMode.OFF) TextButton(onClick = relay::change) { Text("更换") }
            TextButton(onClick = relay::cancel) { Text("取消接力") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            CoverImage(album.coverModel(), Modifier.size(56.dp), cornerRadius = BiliLayout.listCoverCorner)
            Column(Modifier.weight(1f)) {
                Text(album.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${album.artist} · ${TimeUtils.formatHumanDuration(album.durationMs)}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
