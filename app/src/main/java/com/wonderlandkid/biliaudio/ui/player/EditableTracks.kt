package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.util.Diag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.math.roundToInt

internal fun moveTrack(entries: List<QueueEntry>, from: Int, to: Int): List<QueueEntry> {
    if (from !in entries.indices || to !in entries.indices || from == to) return entries
    return entries.toMutableList().apply { add(to, removeAt(from)) }
}

@Composable
internal fun EditableTracks(
    entries: List<QueueEntry>,
    onChange: (List<QueueEntry>) -> Unit,
    modifier: Modifier = Modifier,
    currentIndex: Int = -1,
    isPlaying: Boolean = false,
) {
    if (entries.isEmpty()) {
        Text("暂无可编辑曲目", modifier.padding(Spacing.lg))
        return
    }
    val state = rememberLazyListState()
    val change by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    var source by remember(entries) { mutableIntStateOf(-1) }
    var y by remember { mutableFloatStateOf(0f) }
    var grab by remember { mutableFloatStateOf(0f) }
    fun target() = state.layoutInfo.visibleItemsInfo
        .minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - y) }?.index ?: source
    LaunchedEffect(source) {
        if (source < 0) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val end = state.layoutInfo.viewportEndOffset
            val delta = when {
                y < edge -> y - edge
                y > end - edge -> y - end + edge
                else -> 0f
            }
            if (delta != 0f) state.scrollBy(delta.coerceIn(-edge, edge) / 4)
        }
    }
    // 手势归列表持有，原行滚出可视区后浮层仍然跟手。
    val drag = Modifier.pointerInput(entries, edge) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val row = state.layoutInfo.visibleItemsInfo.firstOrNull {
                down.position.y >= it.offset && down.position.y < it.offset + it.size
            } ?: return@awaitEachGesture
            val i = row.index
            if (entries.getOrNull(i)?.itemId != row.key) return@awaitEachGesture
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            y = press.position.y
            grab = y - row.offset
            source = i
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            Diag.log(DiagTag.NOW_PLAYING, "queue drag start index=$i")
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == press.id } ?: break
                    if (pointer.isConsumed || event.changes.size > 1) break
                    y = pointer.position.y
                    pointer.consume()
                    if (!pointer.pressed) {
                        val to = target()
                        if (i != to) change(moveTrack(entries, i, to))
                        Diag.log(DiagTag.NOW_PLAYING, "queue drag end from=$i to=$to")
                        break
                    }
                }
            } finally { source = -1 }
        }
    }
    val destination = if (source >= 0) target() else -1
    val mark = MaterialTheme.colorScheme.primary
    Box(modifier) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().then(drag)) {
            items(entries.size, key = { entries[it].itemId }, contentType = { "editTrack" }) { i ->
                val marker = if (destination != i || source == i) Modifier else Modifier.drawBehind {
                    val line = if (source < i) size.height else 0f
                    drawLine(mark, Offset(0f, line), Offset(size.width, line), 4.dp.toPx())
                }
                Box(marker.alpha(if (source == i) 0.25f else 1f)) {
                    EditTrack(entries[i], i, i == currentIndex, isPlaying) {
                        change(entries.toMutableList().apply { removeAt(i) })
                    }
                }
            }
        }
        entries.getOrNull(source)?.let { entry ->
            Surface(
                modifier = Modifier.offset { IntOffset(0, (y - grab).roundToInt()) }.padding(horizontal = Spacing.xs),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 12.dp,
            ) {
                EditTrack(entry, source, source == currentIndex, isPlaying, null)
            }
        }
    }
}

@Composable
private fun EditTrack(entry: QueueEntry, index: Int, current: Boolean, playing: Boolean, remove: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            TrackRow(entry.track.title, entry.subtitle, entry.durationMs,
                onClick = null, index = index, isCurrent = current, isPlaying = playing)
        }
        if (remove != null) IconButton(onClick = remove) {
            Icon(Icons.Rounded.RemoveCircleOutline, "移除歌曲")
        } else Spacer(Modifier.width(48.dp))
        Icon(Icons.Rounded.DragHandle, "长按拖动排序", Modifier.size(48.dp).padding(12.dp))
    }
}
