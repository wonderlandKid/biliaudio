package com.wonderlandkid.biliaudio.ui.album

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.SectionHeader
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

/** 分割点编辑页的界面动作集合，避免列表与面板逐层透传大量回调。 */
internal class SplitEditorActions(
    val onTimeInputChange: (String) -> Unit,
    val onTitleInputChange: (String) -> Unit,
    val onUseCurrentPosition: () -> Unit,
    val onAddSegment: () -> Unit,
    val onSort: () -> Unit,
    val onOpenTextImport: () -> Unit,
    val onEditSegment: (Long) -> Unit,
    val onDeleteSegment: (Long) -> Unit,
    val onPreviewSegment: (Long?, PreviewEdge?) -> Unit,
    val onNudge: (Long, Long) -> Unit,
    val onLoop: () -> Unit,
)

@Composable
internal fun SplitEditorContent(
    album: Album,
    state: SplitEditorUiState,
    actions: SplitEditorActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentPadding = PaddingValues(top = Spacing.md, bottom = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        item(key = "albumSummary") {
            AlbumSummaryCard(
                album = album,
                segmentCount = state.segments.size,
                onPreviewAlbum = { actions.onPreviewSegment(null, null) },
            )
        }
        item(key = "addPanel") {
            AddSegmentPanel(
                state = state,
                actions = actions,
            )
        }
        item(key = "segmentsHeader") {
            SectionHeader(
                title = "分割点",
                subtitle = state.summaryText,
                actionLabel = "按时间排序",
                onAction = actions.onSort,
            )
        }
        if (state.segments.isEmpty()) {
            item(key = "segmentsEmpty") {
                EmptyState(
                    title = "尚未分割",
                    description = "可直接文本导入或手动添加，第一个时间点通常是 00:00",
                    actionLabel = "文本导入",
                    onAction = actions.onOpenTextImport,
                )
            }
        } else {
            itemsIndexed(state.segments, key = { _, draft -> draft.key }) { index, draft ->
                val endMs = state.segments.getOrNull(index + 1)?.startMs ?: album.durationMs
                // 播放中且专辑绝对进度落在本段内 → 高亮
                val isCurrent = state.isAlbumInPlayer &&
                    state.albumPositionMs in draft.startMs until endMs
                SegmentRow(
                    index = index,
                    draft = draft,
                    endMs = endMs,
                    isCurrent = isCurrent,
                    loop = state.loopEdges,
                    last = index == state.segments.lastIndex,
                    actions = SegmentRowActions(
                        onEdit = { actions.onEditSegment(draft.key) },
                        onDelete = { actions.onDeleteSegment(draft.key) },
                        onPreview = { actions.onPreviewSegment(draft.key, it) },
                        onLoop = actions.onLoop,
                        onNudge = { tail, delta ->
                            val target = state.segments.getOrNull(if (tail) index + 1 else index)
                            if (target != null) actions.onNudge(target.key, delta)
                        },
                    ),
                )
            }
        }
    }
}

/** 顶部专辑信息卡：封面 / 标题 / 时长 / 分割点数 / 整张试听。 */
@Composable
private fun AlbumSummaryCard(
    album: Album,
    segmentCount: Int,
    onPreviewAlbum: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = RoundedCornerShape(Dimens.cardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            CoverImage(
                // 支持用户自定义本地封面（album.coverModel() 优先本地 File，回退 B 站 URL）
                url = album.coverModel(),
                modifier = Modifier.size(56.dp),
                cornerRadius = 14.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "专辑时长 ${TimeUtils.formatDuration(album.durationMs)} · $segmentCount 个分割点",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onPreviewAlbum) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(Spacing.xxs))
                Text("试听")
            }
        }
    }
}

/** 新增分割点面板：时间 + 歌名 + 取播放位置 + 添加。 */
@Composable
private fun AddSegmentPanel(
    state: SplitEditorUiState,
    actions: SplitEditorActions,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = RoundedCornerShape(Dimens.cardCorner),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "新增分割点",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = actions.onOpenTextImport,
                    contentPadding = PaddingValues(horizontal = Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(Spacing.xxs))
                    Text("文本导入", maxLines = 1)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.timeInput,
                    onValueChange = actions.onTimeInputChange,
                    modifier = Modifier.weight(0.45f),
                    label = { Text("时间") },
                    placeholder = { Text("mm:ss") },
                    singleLine = true,
                    isError = state.inputError != null,
                    shape = RoundedCornerShape(14.dp),
                )
                OutlinedTextField(
                    value = state.titleInput,
                    onValueChange = actions.onTitleInputChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("歌名") },
                    placeholder = { Text("第 ${state.segments.size + 1} 首") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            }
            if (state.inputError != null) {
                Text(
                    text = state.inputError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedButton(
                    onClick = actions.onUseCurrentPosition,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(percent = 50),
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(Spacing.xxs))
                    Text("用当前位置", maxLines = 1)
                }
                Button(
                    onClick = actions.onAddSegment,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(percent = 50),
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(Spacing.xxs))
                    Text("添加", maxLines = 1)
                }
            }
            Text(
                text = if (state.isAlbumInPlayer) {
                    "当前播放位置 ${formatSplitTime(state.albumPositionMs)}，点「用当前位置」自动吸附到 0.5 秒"
                } else {
                    "支持 mm:ss / mm:ss.SSS；先在下方试听本专辑，就能一键取当前播放位置"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private class SegmentRowActions(
    val onEdit: () -> Unit,
    val onDelete: () -> Unit,
    val onPreview: (PreviewEdge?) -> Unit,
    val onLoop: () -> Unit,
    val onNudge: (Boolean, Long) -> Unit,
)

/** 单个分割点行：序号 + 时间区间 + 歌名 + 试听/删除。 */
@Composable
private fun SegmentRow(
    index: Int,
    draft: SegmentDraft,
    endMs: Long,
    isCurrent: Boolean,
    loop: Boolean,
    last: Boolean,
    actions: SegmentRowActions,
) {
    val containerColor = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (isCurrent) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = actions.onEdit,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column {
            var edge by remember(draft.key) { mutableStateOf<PreviewEdge?>(null) }
            Row(
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SegmentIndexBadge(index = index, isCurrent = isCurrent)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatSplitTime(draft.startMs)} → ${formatSplitTime(endMs)}" +
                            " · ${TimeUtils.formatDuration(endMs - draft.startMs)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isCurrent) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { actions.onPreview(null) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "从此处试听",
                        tint = if (isCurrent) contentColor else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = actions.onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = if (isCurrent) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { edge = PreviewEdge.HEAD; actions.onPreview(edge) }) { Text("听开头") }
                TextButton(onClick = { edge = PreviewEdge.TAIL; actions.onPreview(edge) }) { Text("听结尾") }
                TextButton(onClick = actions.onLoop) { Text(if (loop) "循环开" else "循环关") }
            }
            edge?.let { selected ->
                SegmentPreviewControls(
                    selected = selected,
                    last = last,
                    startMs = draft.startMs,
                    endMs = endMs,
                    onDismiss = { edge = null },
                    onNudge = actions.onNudge,
                )
            }
        }
    }
}

@Composable
private fun SegmentIndexBadge(index: Int, isCurrent: Boolean) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(
                if (isCurrent) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelLarge,
            color = if (isCurrent) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
    }
}

/** 试听边界微调区：听开头/听结尾展开后调整起止时间。 */
@Composable
private fun SegmentPreviewControls(
    selected: PreviewEdge,
    last: Boolean,
    startMs: Long,
    endMs: Long,
    onDismiss: () -> Unit,
    onNudge: (Boolean, Long) -> Unit,
) {
    val tail = selected == PreviewEdge.TAIL
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = onDismiss) {
            Text(if (tail && last) "专辑终点 · 收起" else
                "调整${if (tail) "结尾" else "开头"} ${formatSplitTime(if (tail) endMs else startMs)} · 收起")
        }
    }
    if (!tail || !last) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (delta in listOf(-1000L, -100L, 100L, 1000L)) {
                TextButton(onClick = { onNudge(tail, delta) }, contentPadding = PaddingValues(0.dp)) {
                    Text(when (delta) {
                        -1000L -> "−1 秒"
                        -100L -> "−0.1 秒"
                        100L -> "+0.1 秒"
                        else -> "+1 秒"
                    })
                }
            }
        }
    }
}

/** 分割点时间文案：整秒 mm:ss，带毫秒则 mm:ss.SSS。 */
internal fun formatSplitTime(ms: Long): String =
    if (ms % 1000L == 0L) TimeUtils.formatDuration(ms) else TimeUtils.formatDurationPrecise(ms)
