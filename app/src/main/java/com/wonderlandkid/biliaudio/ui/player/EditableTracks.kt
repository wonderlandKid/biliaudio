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

internal data class QueueBlock(
    val groupId: String?,
    val entries: List<QueueEntry>,
    val start: Int,
) {
    val isGroup: Boolean get() = groupId != null
    val key: String get() = groupId?.let { "header:${entries.first().itemId}" } ?: entryKey(entries.first())
}

private fun entryKey(entry: QueueEntry) = "track:${entry.itemId}"

private fun QueueEntry.effectiveGroup(): String? = groupId?.takeIf { it.isNotBlank() }

internal fun List<QueueEntry>.toBlocks(): List<QueueBlock> = buildList {
    var start = 0
    while (start < this@toBlocks.size) {
        val group = this@toBlocks[start].effectiveGroup()
        var end = start + 1
        if (group != null) {
            while (end < this@toBlocks.size && this@toBlocks[end].effectiveGroup() == group) end++
        }
        add(QueueBlock(group, this@toBlocks.subList(start, end), start))
        start = end
    }
}

/** 顶层拖动只移动整块，禁止把散曲或别的分组混入当前分组。 */
internal fun moveBlock(entries: List<QueueEntry>, from: Int, to: Int): List<QueueEntry> {
    val blocks = entries.toBlocks()
    if (from !in blocks.indices || to !in blocks.indices || from == to) return entries
    return blocks.toMutableList().apply { add(to, removeAt(from)) }.flatMap { it.entries }
}

internal fun removeBlock(entries: List<QueueEntry>, block: QueueBlock) =
    entries.toMutableList().apply { subList(block.start, block.start + block.entries.size).clear() }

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
    val blocks = remember(entries) { entries.toBlocks() }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    // 临时插播可能将一个专辑分成两段，禁止单独修改任一段。
    val split = remember(blocks) { blocks.mapNotNull { it.groupId }.groupingBy { it }.eachCount() }
    fun editable(block: QueueBlock) = block.groupId == null || split[block.groupId] == 1
    val state = rememberLazyListState()
    val change by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    var source by remember(entries) { mutableIntStateOf(-1) }
    var y by remember { mutableFloatStateOf(0f) }
    var grab by remember { mutableFloatStateOf(0f) }
    fun hit() = state.layoutInfo.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - y) }
    val targets: Map<Any, Int> = remember(blocks) {
        buildMap {
            blocks.forEachIndexed { i, block ->
                put(block.key, i)
                if (block.isGroup) block.entries.forEach { put(entryKey(it), i) }
            }
        }
    }
    fun target(): Int {
        val index = targets[hit()?.key] ?: return source
        return if (editable(blocks[index])) index else source
    }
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
            val i = targets[row.key] ?: return@awaitEachGesture
            if (row.key != blocks[i].key || !editable(blocks[i])) return@awaitEachGesture
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            y = press.position.y
            grab = y - row.offset
            source = i
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            Diag.log(DiagTag.NOW_PLAYING, "queue drag start block=$i")
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == press.id } ?: break
                    if (pointer.isConsumed || event.changes.size > 1) break
                    y = pointer.position.y
                    pointer.consume()
                    if (!pointer.pressed) {
                        val to = target()
                        if (i != to) change(moveBlock(entries, i, to))
                        Diag.log(DiagTag.NOW_PLAYING, "queue drag end from=$i to=$to")
                        break
                    }
                }
            } finally { source = -1 }
        }
    }
    val destination = if (source >= 0) target() else -1
    val mark = MaterialTheme.colorScheme.primary
    fun Modifier.dropLine(i: Int, below: Boolean): Modifier {
        if (destination != i || source == i || (source < i) != below) return this
        return drawBehind {
            val line = if (below) size.height else 0f
            drawLine(mark, Offset(0f, line), Offset(size.width, line), 4.dp.toPx())
        }
    }
    Box(modifier) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().then(drag)) {
            blocks.forEachIndexed { i, block ->
                val open = expanded[block.key] == true
                item(key = block.key, contentType = "editBlock") {
                    val marker = Modifier.dropLine(i, false)
                        .then(if (open) Modifier else Modifier.dropLine(i, true))
                    Box(marker.alpha(if (source == i) 0.25f else 1f)) {
                        EditBlock(block, open, currentIndex, isPlaying, editable(block),
                            toggle = { expanded[block.key] = !open },
                            remove = { change(removeBlock(entries, block)) })
                    }
                }
                if (block.isGroup && open) {
                    items(block.entries.size, key = { entryKey(block.entries[it]) }, contentType = { "track" }) { offset ->
                        val entry = block.entries[offset]
                        val last = offset == block.entries.lastIndex
                        Box(if (last) Modifier.dropLine(i, true) else Modifier) {
                            AlbumTrack(last && i < blocks.lastIndex) {
                                TrackRow(entry.track.title, entry.artist, entry.durationMs,
                                    onClick = null, index = offset,
                                    isCurrent = currentIndex == block.start + offset, isPlaying = isPlaying)
                            }
                        }
                    }
                }
            }
        }
        blocks.getOrNull(source)?.let { block ->
            Surface(
                modifier = Modifier.offset { IntOffset(0, (y - grab).roundToInt()) }.padding(horizontal = Spacing.xs),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 12.dp,
            ) {
                EditBlock(block, false, currentIndex, isPlaying, true, toggle = null, remove = null)
            }
        }
    }
}

@Composable
private fun EditBlock(
    block: QueueBlock, open: Boolean, current: Int, playing: Boolean, editable: Boolean,
    toggle: (() -> Unit)?, remove: (() -> Unit)?,
) {
    val first = block.entries.first()
    val active = current in block.start until block.start + block.entries.size
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (block.isGroup) {
                val subtitle = if (active && !open) block.entries[current - block.start].track.title
                    else "${first.artist} · ${block.entries.size} 首"
                AlbumHeader(first, subtitle, open, active, playing, toggle)
            } else {
                TrackRow(first.track.title, "${first.artist} · ${first.albumTitle}", first.durationMs,
                    onClick = null, index = block.start, isCurrent = active, isPlaying = playing)
            }
        }
        if (editable) {
            if (remove != null) IconButton(onClick = remove) {
                Icon(Icons.Rounded.RemoveCircleOutline, if (block.isGroup) "移除整张专辑" else "移除散曲")
            }
            Icon(Icons.Rounded.DragHandle, "长按拖动排序", Modifier.size(48.dp).padding(12.dp))
        }
    }
}
