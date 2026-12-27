package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.components.BiliActionMenuItem
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 连续且 groupId 相同的条目组成一个分组；groupId 为空的条目是独立散曲。 */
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

internal fun moveInGroup(entries: List<QueueEntry>, itemId: String, toOffset: Int): List<QueueEntry> {
    val index = entries.indexOfFirst { it.itemId == itemId }
    val entry = entries.getOrNull(index) ?: return entries
    val group = entry.effectiveGroup() ?: return entries
    val block = entries.toBlocks().firstOrNull { it.groupId == group && index in it.start until it.start + it.entries.size }
        ?: return entries
    val from = index - block.start
    val to = toOffset.coerceIn(0, block.entries.lastIndex)
    if (from == to) return entries
    val reordered = block.entries.toMutableList().apply { add(to, removeAt(from)) }
    return entries.replaceBlock(block, reordered)
}

// 插播会把相同组号分成两段，只编辑当前可见的连续片段。
internal fun List<QueueEntry>.replaceBlock(block: QueueBlock, replacement: List<QueueEntry>): List<QueueEntry> {
    if (replacement == block.entries) return this
    return toMutableList().apply {
        subList(block.start, block.start + block.entries.size).clear()
        addAll(block.start, replacement)
    }
}

/** 把组内条目移出为散曲，插入到原顶层块的第 [toBlock] 个位置（在 [0, blocks.size] 之间）。 */
internal fun detachTrack(entries: List<QueueEntry>, itemId: String, toBlock: Int): List<QueueEntry> {
    val item = entries.firstOrNull { it.itemId == itemId } ?: return entries
    if (item.effectiveGroup() == null) return entries
    val blocks = entries.toBlocks()
    val target = toBlock.coerceIn(0, blocks.size)
    val detached = item.copy(groupId = null)
    val result = mutableListOf<QueueEntry>()
    blocks.forEachIndexed { index, block ->
        if (index == target) result += detached
        result += block.entries.filter { it.itemId != itemId }
    }
    if (target == blocks.size) result += detached
    return result
}

internal fun deleteEntry(entries: List<QueueEntry>, itemId: String): List<QueueEntry> =
    if (entries.none { it.itemId == itemId }) entries else entries.filterNot { it.itemId == itemId }

private data class EditRow(val block: Int, val offset: Int, val entry: QueueEntry) {
    val header get() = offset < 0
    val key get() = if (header) "header:${entry.itemId}" else entryKey(entry)
    val groupedTrack get() = !header && entry.groupId != null
}

@Composable
internal fun EditableTracks(
    entries: List<QueueEntry>,
    onChange: (List<QueueEntry>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(entries) { entries.toBlocks() }
    val collapsed = remember { mutableStateMapOf<String, Boolean>() }
    val rows = remember(blocks, collapsed.toMap()) {
        buildList {
            blocks.forEachIndexed { index, block ->
                if (block.isGroup) {
                    add(EditRow(index, -1, block.entries.first()))
                    if (collapsed[block.key] == true) return@forEachIndexed
                }
                block.entries.forEachIndexed { offset, entry -> add(EditRow(index, offset, entry)) }
            }
        }
    }
    if (rows.isEmpty()) {
        Text("暂无可编辑曲目", modifier.padding(Spacing.lg))
        return
    }
    val state = rememberLazyListState()
    val change by rememberUpdatedState(onChange)
    var drag by remember(rows) { mutableStateOf<EditRow?>(null) }
    var y by remember { mutableFloatStateOf(0f) }
    fun hit() = state.layoutInfo.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2f - y) }
    fun commit(source: EditRow) {
        val hit = hit() ?: return
        val target = rows.getOrNull(hit.index) ?: return
        val result = when {
            !source.groupedTrack -> moveBlock(entries, source.block, target.block)
            source.block == target.block -> moveInGroup(entries, source.entry.itemId, target.offset)
            else -> detachTrack(entries, source.entry.itemId, target.block + if (y > hit.offset + hit.size / 2f) 1 else 0)
        }
        if (result != entries) change(result)
    }

    // 监听器挂在列表上，拖出屏幕后原行被回收也不会中断手势。
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(drag) {
        if (drag == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val height = state.layoutInfo.viewportEndOffset
            val delta = when {
                y < edge -> y - edge
                y > height - edge -> y - height + edge
                else -> 0f
            }
            if (delta != 0f) state.scrollBy(delta.coerceIn(-edge, edge) / 4)
        }
    }
    val handle = Modifier.pointerInput(rows) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x < size.width - edge) return@awaitEachGesture
            y = down.position.y
            val source = hit()?.let { rows.getOrNull(it.index) } ?: return@awaitEachGesture
            down.consume()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    y = pointer.position.y
                    if (kotlin.math.abs(y - down.position.y) > viewConfiguration.touchSlop) drag = source
                    pointer.consume()
                    if (!pointer.pressed) {
                        if (drag != null) commit(source)
                        break
                    }
                } while (true)
            } finally { drag = null }
        }
    }
    val target = if (drag == null) null else hit()?.key
    LazyColumn(state = state, modifier = modifier.then(handle)) {
        items(rows, key = { it.key }, contentType = { it.header }) { row ->
            val block = blocks[row.block]
            val entry = row.entry
            val group = block.groupId
            val colors = MaterialTheme.colorScheme
            val fill = when {
                row.key == target -> colors.primaryContainer
                row == drag -> colors.surfaceContainerHigh
                else -> Color.Transparent
            }
            Row(
                Modifier.fillMaxWidth().background(fill)
                    .then(if (row.header) Modifier.clickable { collapsed[row.key] = collapsed[row.key] != true } else Modifier)
                    .padding(start = if (row.groupedTrack) Spacing.xxl else BiliLayout.pageHorizontal)
                    .heightIn(min = 60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row.header) {
                    CoverImage(entry.coverModel(), Modifier.size(40.dp), cornerRadius = BiliLayout.listCoverCorner)
                    Icon(if (collapsed[row.key] == true) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, "展开或收起")
                }
                Column(Modifier.weight(1f)) {
                    Text(if (row.header) entry.albumTitle else entry.track.title,
                        style = if (row.header) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (row.header) "${block.entries.size} 首" else entry.artist,
                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "编辑操作") }
                    DropdownMenu(menu, { menu = false }) {
                        fun updateEntries(updated: List<QueueEntry>) { menu = false; change(updated) }
                        if (row.header && group != null) {
                            fun replace(songs: List<QueueEntry>) = updateEntries(entries.replaceBlock(block, songs))
                            BiliActionMenuItem("恢复曲序", Icons.Rounded.RestartAlt) { replace(block.entries.sortedBy { it.track.index }) }
                            BiliActionMenuItem("解散分组", Icons.Rounded.Layers) { replace(block.entries.map { it.copy(groupId = null) }) }
                            BiliActionMenuItem("删除整组", Icons.Rounded.DeleteOutline, destructive = true) {
                                replace(emptyList())
                            }
                        } else {
                            if (group != null) BiliActionMenuItem("移出分组", Icons.Rounded.RemoveCircleOutline) {
                                updateEntries(detachTrack(entries, entry.itemId, row.block + 1))
                            }
                            BiliActionMenuItem("移除歌曲", Icons.Rounded.DeleteOutline, destructive = true) {
                                updateEntries(deleteEntry(entries, entry.itemId))
                            }
                        }
                    }
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.DragHandle, "拖动排序")
                }
            }
        }
    }
}
