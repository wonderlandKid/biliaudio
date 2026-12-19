package com.wonderlandkid.biliaudio.ui.album

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wonderlandkid.biliaudio.data.impl.SplitTextParser
import com.wonderlandkid.biliaudio.ui.components.ImportTimeFormatSelector
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

/** 编辑单个分割点的弹窗（时间 + 歌名）。 */
@Composable
internal fun EditSegmentDialog(
    draft: SegmentDraft,
    albumDurationMs: Long,
    existingStartMs: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (startMs: Long, title: String) -> Unit,
) {
    var timeText by remember(draft.key) { mutableStateOf(formatSplitTime(draft.startMs)) }
    var titleText by remember(draft.key) { mutableStateOf(draft.title) }
    var errorText by remember(draft.key) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑分割点") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value = timeText,
                    onValueChange = {
                        timeText = it
                        errorText = null
                    },
                    label = { Text("时间（mm:ss）") },
                    singleLine = true,
                    isError = errorText != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = { Text("歌名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorText?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = TimeUtils.parseTimeToMs(timeText)
                    when {
                        parsed == null -> errorText = "时间格式不正确，请输入 mm:ss"
                        parsed < 0L -> errorText = "时间不能为负数"
                        parsed in existingStartMs -> errorText = "该时间点已存在，请换一个"
                        parsed >= albumDurationMs -> errorText = "不能超过专辑总时长"
                        else -> onConfirm(parsed, titleText)
                    }
                },
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 「文本导入分割点」弹窗：粘贴文本 → 实时识别 → 替换 / 追加。 */
@Composable
internal fun TextImportDialog(
    text: String,
    result: SplitTextParser.Result?,
    timeFormat: SplitTextParser.TimeFormat,
    existingSegmentCount: Int,
    albumDurationMs: Long,
    onTimeFormatChange: (SplitTextParser.TimeFormat) -> Unit,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onImport: (replace: Boolean) -> Unit,
) {
    var showReplaceConfirm by remember { mutableStateOf(false) }
    val parsedCount = result?.segments?.size ?: 0
    val canImport = parsedCount > 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl),
            shape = RoundedCornerShape(Dimens.cardCorner),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Column {
                    Text(
                        text = "文本导入分割点",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "每行一首，三种格式可混用；粘贴后自动识别。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = "示例（三种格式可混用）：\n1.Breakaway00:00\n00:00 Tap Out\nOh! Darling 10:50",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 8,
                    maxLines = 10,
                    shape = RoundedCornerShape(16.dp),
                )
                ImportTimeFormatSelector(
                    selected = timeFormat,
                    onSelect = onTimeFormatChange,
                )
                TextImportSummary(result = result, albumDurationMs = albumDurationMs)
                TextImportActionsRow(
                    canImport = canImport,
                    hasExistingSegments = existingSegmentCount > 0,
                    onReplaceClick = {
                        if (existingSegmentCount > 0) {
                            showReplaceConfirm = true
                        } else {
                            onImport(true)
                        }
                    },
                    onAppendClick = { onImport(false) },
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("取消")
                }
            }
        }
    }

    if (showReplaceConfirm) {
        ConfirmReplaceSegmentsDialog(
            existingSegmentCount = existingSegmentCount,
            parsedCount = parsedCount,
            onConfirm = {
                showReplaceConfirm = false
                onImport(true)
            },
            onDismiss = { showReplaceConfirm = false },
        )
    }
}

@Composable
private fun TextImportActionsRow(
    canImport: Boolean,
    hasExistingSegments: Boolean,
    onReplaceClick: () -> Unit,
    onAppendClick: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextButton(
            onClick = onReplaceClick,
            enabled = canImport,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Spacing.sm),
        ) {
            Text(
                text = "替换全部分割点",
                maxLines = 1,
                color = if (hasExistingSegments && canImport) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Button(
            onClick = onAppendClick,
            enabled = canImport,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(percent = 50),
            contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),
        ) {
            Text("追加到末尾", maxLines = 1)
        }
    }
}

@Composable
private fun ConfirmReplaceSegmentsDialog(
    existingSegmentCount: Int,
    parsedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("替换全部分割点？") },
        text = {
            Text(
                "将清除当前 $existingSegmentCount 个分割点，替换为文本识别出的 $parsedCount 个。\n" +
                    "点「保存」后才会写入专辑。",
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("替换", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 文本识别结果摘要：识别/跳过数量、格式提示、跳过行前 3 条、超时长提示。 */
@Composable
private fun TextImportSummary(
    result: SplitTextParser.Result?,
    albumDurationMs: Long,
) {
    if (result == null) {
        Text(
            text = "支持 `1.Breakaway00:00` / `00:00 Tap Out` / `Oh! Darling 10:50` 三种写法",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (result.segments.isEmpty()) {
        Text(
            text = "未识别到分割点：请确认每行都包含时间（mm:ss）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        return
    }
    val skippedCount = result.skippedLines.size
    val outOfRangeCount =
        if (albumDurationMs > 0L) result.segments.count { it.startMs >= albumDurationMs } else 0
    Text(
        text = "识别 ${result.segments.size} 个分割点" +
            if (skippedCount > 0) " · 跳过 $skippedCount 行" else "",
        style = MaterialTheme.typography.titleSmall,
    )
    Text(
        text = result.styleHint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (outOfRangeCount > 0) {
        Text(
            text = "其中 $outOfRangeCount 个时间点超出专辑时长，导入时会跳过",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (result.skippedLines.isNotEmpty()) {
        Text(
            text = "跳过的行（前 3 条）：",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        result.skippedLines.take(3).forEach { line ->
            Text(
                text = "· ${line.take(60)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (result.skippedLines.size > 3) {
            Text(
                text = "…共 ${result.skippedLines.size} 行",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
