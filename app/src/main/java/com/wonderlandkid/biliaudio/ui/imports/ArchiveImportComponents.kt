package com.wonderlandkid.biliaudio.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.data.model.ArchiveItemAction
import com.wonderlandkid.biliaudio.data.model.ArchiveItemResult
import com.wonderlandkid.biliaudio.data.model.ArchiveParseError
import com.wonderlandkid.biliaudio.data.model.ArchivePreview
import com.wonderlandkid.biliaudio.data.model.ArchivePreviewItem
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.theme.Spacing

// ---------------------------------------------------------------------------
// 归档 / 批量导入：模式选择 / 格式说明 / 预览 / 结果
// ---------------------------------------------------------------------------

/** 导入模式文案。 */
fun archiveModeLabel(mode: ArchiveImportMode): String = when (mode) {
    ArchiveImportMode.MERGE -> "合并导入"
    ArchiveImportMode.SEGMENTS_ONLY -> "仅更新分割点"
    ArchiveImportMode.REPLACE -> "覆盖全库"
}

private fun archiveModeDescription(mode: ArchiveImportMode): String = when (mode) {
    ArchiveImportMode.MERGE ->
        "按 BV 号 + 分 P 匹配：不存在则新建，已存在则更新元信息与分曲（保留播放次数）。"

    ArchiveImportMode.SEGMENTS_ONLY ->
        "只替换已存在专辑的分曲时间点；不新建专辑，也不修改标题/艺术家等元信息。"

    ArchiveImportMode.REPLACE ->
        "先校验备份并自动备份当前音乐库，再替换在线专辑；手机文件夹导入的专辑会保留。"
}

/** 导入模式单选（胶囊分段按钮）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveModeSelector(
    mode: ArchiveImportMode,
    onSelect: (ArchiveImportMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    ImportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(text = "导入模式", style = MaterialTheme.typography.titleMedium)
            val modes = listOf(ArchiveImportMode.MERGE, ArchiveImportMode.SEGMENTS_ONLY)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                modes.forEachIndexed { index, candidate ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        selected = candidate == mode,
                        onClick = { onSelect(candidate) },
                        label = { Text(archiveModeLabel(candidate)) },
                    )
                }
            }
            Text(
                text = archiveModeDescription(mode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        }
    }
}

/**
 * 「格式说明」折叠卡：归档 JSON 字段、示例与旧格式都收在这里，默认收起。
 */
@Composable
fun ArchiveFormatGuide(
    sampleSegmentJson: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    BiliGroup(modifier = modifier, contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "格式说明",
            subtitle = "归档 JSON 字段、示例和兼容的旧格式",
            onClick = { expanded = !expanded },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            trailing = {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        if (expanded) {
            Column(
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.lg,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = "推荐归档 JSON（*.biliaudio.json）：一个文件承载「专辑 + 分曲时间点」，" +
                        "支持单张专辑分享和评论区分割点导入。整库恢复在设置中进行。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "核心字段：format=\"biliaudio-library\"、version、albums[]" +
                        "（每项 bvid 或 url、page、title / artist 可选、segments[]）。" +
                        "分曲时间点二选一：startMs（毫秒整数）或 start（00:00 / 00:45 / 01:02:03.500）。",
                    style = MaterialTheme.typography.bodySmall,
                )
                CodeBlock(text = sampleSegmentJson.ifBlank { "（示例生成失败，请参考 docs/LIBRARY_ARCHIVE.md）" })
                Text(
                    text = "也兼容旧「快捷导入」格式，系统会自动识别：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CodeBlock(
                    text = "JSON 数组：[{\"bvid\":\"BV1GJ411x7h7\",\"title\":\"专辑名\"," +
                        "\"segments\":[{\"start\":\"00:00\",\"name\":\"曲目一\"}]}]\n" +
                        "CSV：每行 BV号,专辑名,艺术家,时间点,歌名（同一 BV 多行自动合并）\n" +
                        "文本块：第一行「BV号 专辑名」，后续缩进行「mm:ss 歌名」，空行分隔专辑",
                )
            }
        }
    }
}

/** 预览卡片头：识别格式、专辑数、分曲数、是否含设置。 */
@Composable
fun ArchivePreviewCard(
    preview: ArchivePreview,
    modifier: Modifier = Modifier,
) {
    ImportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = "解析预览",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                InfoPill(
                    text = when (preview.recognizedAs) {
                        "biliaudio-library" -> "归档格式 v1"
                        "legacy-batch" -> "兼容旧格式"
                        else -> preview.recognizedAs
                    },
                )
            }
            Text(
                text = "以下为计划动作，尚未写入数据库；确认无误后点「开始导入」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                InfoPill("专辑 ${preview.albumCount}")
                InfoPill("分曲 ${preview.trackCount}")
                InfoPill(if (preview.hasSettings) "含设置" else "无设置")
            }
        }
    }
}

/** 单条预览项：标题 / BV 号 / 分曲数 / 计划动作徽章 / note。 */
@Composable
fun ArchivePreviewItemRow(
    item: ArchivePreviewItem,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md - 2.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title.ifBlank { item.albumKey.ifBlank { "（未识别条目）" } },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                ArchiveActionBadge(item.plannedAction)
            }
            Text(
                text = buildString {
                    if (item.albumKey.isNotBlank()) append(item.albumKey)
                    if (isNotEmpty()) append(" · ")
                    append("${item.segmentCount} 个分曲")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.note.isNullOrBlank()) {
                Text(
                    text = item.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

/** 导入结果卡片头：模式 + 统计（新建/更新/分曲更新/跳过/失败）+ 覆盖模式自动备份路径。 */
@Composable
fun ArchiveImportReportCard(
    report: ArchiveImportReport,
    modifier: Modifier = Modifier,
) {
    ImportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(
                    text = "导入完成",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                InfoPill(archiveModeLabel(report.mode))
            }
            // 统计
            Row(modifier = Modifier.fillMaxWidth()) {
                ArchiveStatColumn("新建", report.createdCount, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                ArchiveStatColumn("更新", report.updatedCount, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                ArchiveStatColumn(
                    "分曲更新",
                    report.segmentsUpdatedCount,
                    MaterialTheme.colorScheme.secondary,
                    Modifier.weight(1f),
                )
                ArchiveStatColumn(
                    "跳过",
                    report.skippedCount,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    Modifier.weight(1f),
                )
                ArchiveStatColumn("失败", report.failedCount, MaterialTheme.colorScheme.error, Modifier.weight(1f))
            }

        }
    }
}

/** 单条导入结果行：动作徽章 + 专辑信息 + 中文原因。 */
@Composable
fun ArchiveItemResultRow(
    result: ArchiveItemResult,
    modifier: Modifier = Modifier,
) {
    val isFailed = result.action == ArchiveItemAction.FAILED
    val isSkipped = result.action == ArchiveItemAction.SKIPPED
    val container = when {
        isFailed -> MaterialTheme.colorScheme.errorContainer
        isSkipped -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val foreground = when {
        isFailed -> MaterialTheme.colorScheme.onErrorContainer
        isSkipped -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = foreground,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = when {
                    isFailed -> Icons.Rounded.ErrorOutline
                    isSkipped -> Icons.Rounded.Info
                    else -> Icons.Rounded.CheckCircle
                },
                contentDescription = null,
                tint = foreground,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result.title.ifBlank { result.albumKey },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    ArchiveActionBadge(result.action)
                    Text(
                        text = result.albumKey,
                        style = MaterialTheme.typography.bodySmall,
                        color = foreground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!result.message.isNullOrBlank()) {
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = foreground,
                    )
                }
            }
        }
    }
}

/** 解析错误行（旧格式中无法识别的单条条目）。 */
@Composable
fun ArchiveParseErrorRow(
    error: ArchiveParseError,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = error.source.ifBlank { "未知条目" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = error.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

/** 计划动作 / 导入结果徽章。 */
@Composable
fun ArchiveActionBadge(
    action: ArchiveItemAction,
    modifier: Modifier = Modifier,
) {
    val (label, container, content) = when (action) {
        ArchiveItemAction.CREATED -> Triple(
            "新建",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )

        ArchiveItemAction.UPDATED -> Triple(
            "更新",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )

        ArchiveItemAction.SEGMENTS_UPDATED -> Triple(
            "仅更新分曲",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )

        ArchiveItemAction.SKIPPED -> Triple(
            "跳过",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )

        ArchiveItemAction.FAILED -> Triple(
            "失败",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = container,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun ArchiveStatColumn(
    label: String,
    value: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = color,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
