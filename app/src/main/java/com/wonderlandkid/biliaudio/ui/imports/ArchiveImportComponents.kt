package com.wonderlandkid.biliaudio.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import com.wonderlandkid.biliaudio.ui.components.BiliChoiceButtons
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

internal fun archiveModeDescription(mode: ArchiveImportMode): String = when (mode) {
    ArchiveImportMode.MERGE ->
        "按 BV 号 + 分 P 匹配：不存在则新建，已存在则更新元信息与分曲（保留播放次数）。"

    ArchiveImportMode.SEGMENTS_ONLY ->
        "只替换已存在专辑的分曲时间点；不新建专辑，也不修改标题/艺术家等元信息。"

    ArchiveImportMode.REPLACE ->
        "先校验备份并自动备份当前音乐库，再替换在线专辑；手机文件夹导入的专辑会保留。"
}

/** 归档卡片共用容器：统一卡片内边距与内容间距。 */
@Composable
private fun ArchiveCard(
    modifier: Modifier = Modifier,
    spacing: Dp = Spacing.md,
    content: @Composable ColumnScope.() -> Unit,
) {
    ImportCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** 导入模式单选（胶囊分段按钮）。 */
@Composable
fun ArchiveModeSelector(
    mode: ArchiveImportMode,
    onSelect: (ArchiveImportMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    ArchiveCard(modifier = modifier) {
        Text(text = "导入模式", style = MaterialTheme.typography.titleMedium)
        val modes = listOf(ArchiveImportMode.MERGE, ArchiveImportMode.SEGMENTS_ONLY)
        BiliChoiceButtons(
            labels = modes.map(::archiveModeLabel),
            selectedIndex = modes.indexOf(mode),
            onSelect = { onSelect(modes[it]) },
        )
        Text(
            text = archiveModeDescription(mode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    ArchiveCard(modifier = modifier, spacing = Spacing.sm) {
        ArchiveCardHeader(
            icon = Icons.Rounded.Info,
            iconSize = 20.dp,
            title = "解析预览",
            badge = when (preview.recognizedAs) {
                "biliaudio-library" -> "归档格式 v1"
                "legacy-batch" -> "兼容旧格式"
                else -> preview.recognizedAs
            },
        )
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

/** 单条预览项：标题 / BV 号 / 分曲数 / 计划动作徽章 / note。 */
@Composable
fun ArchivePreviewItemRow(
    item: ArchivePreviewItem,
    modifier: Modifier = Modifier,
) {
    val meta = buildString {
        if (item.albumKey.isNotBlank()) append(item.albumKey)
        if (isNotEmpty()) append(" · ")
        append("${item.segmentCount} 个分曲")
    }
    ArchiveItemRow(
        action = item.plannedAction,
        title = item.title.ifBlank { item.albumKey.ifBlank { "（未识别条目）" } },
        meta = meta,
        note = item.note,
        preview = true,
        modifier = modifier,
    )
}

/** 导入结果卡片头：模式 + 统计（新建/更新/分曲更新/跳过/失败）。 */
@Composable
fun ArchiveImportReportCard(
    report: ArchiveImportReport,
    modifier: Modifier = Modifier,
) {
    ArchiveCard(modifier = modifier) {
        ArchiveCardHeader(
            icon = Icons.Rounded.CheckCircle,
            iconSize = 22.dp,
            title = "导入完成",
            badge = archiveModeLabel(report.mode),
        )
        ArchiveReportStats(report)
    }
}

/** 导入结果五项统计；归档结果卡片与目录恢复结果弹窗共用。 */
@Composable
internal fun ArchiveReportStats(
    report: ArchiveImportReport,
    modifier: Modifier = Modifier,
) {
    val stats = listOf(
        Triple("新建", report.createdCount, MaterialTheme.colorScheme.primary),
        Triple("更新", report.updatedCount, MaterialTheme.colorScheme.tertiary),
        Triple("分曲更新", report.segmentsUpdatedCount, MaterialTheme.colorScheme.secondary),
        Triple("跳过", report.skippedCount, MaterialTheme.colorScheme.onSurfaceVariant),
        Triple("失败", report.failedCount, MaterialTheme.colorScheme.error),
    )
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        stats.forEach { (label, value, color) ->
            Text("$label $value", style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun ArchiveCardHeader(
    icon: ImageVector,
    iconSize: Dp,
    title: String,
    badge: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(iconSize),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        InfoPill(badge)
    }
}

/** 单条导入结果行：动作徽章 + 专辑信息 + 中文原因。 */
@Composable
fun ArchiveItemResultRow(
    result: ArchiveItemResult,
    modifier: Modifier = Modifier,
) {
    ArchiveItemRow(
        action = result.action,
        title = result.title.ifBlank { result.albumKey },
        meta = result.albumKey,
        note = result.message,
        preview = false,
        modifier = modifier,
    )
}

/** 预览项与结果项共用行布局：标题、动作徽章、元信息、补充说明。 */
@Composable
private fun ArchiveItemRow(
    action: ArchiveItemAction,
    title: String,
    meta: String,
    note: String?,
    preview: Boolean,
    modifier: Modifier,
) {
    ArchiveRowSurface(if (preview) null else action, modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            ArchiveActionBadge(action)
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = if (preview) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            )
        }
        if (!note.isNullOrBlank()) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = if (preview) MaterialTheme.colorScheme.outline else Color.Unspecified,
            )
        }
    }
}

/** 预览没有执行结果，使用中性底色。成功项共用主色，徽章区分具体动作。 */
@Composable
private fun ArchiveRowSurface(
    result: ArchiveItemAction?,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (containerColor, contentColor) = when (result) {
        null -> colors.surfaceContainerHigh to colors.onSurface
        ArchiveItemAction.FAILED, ArchiveItemAction.SKIPPED -> archiveBadgeColors(result)
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (result != null) {
                Icon(
                    imageVector = archiveActionIcon(result),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), content = content)
        }
    }
}

private fun archiveActionLabel(action: ArchiveItemAction): String = when (action) {
    ArchiveItemAction.CREATED -> "新建"
    ArchiveItemAction.UPDATED -> "更新"
    ArchiveItemAction.SEGMENTS_UPDATED -> "仅更新分曲"
    ArchiveItemAction.SKIPPED -> "跳过"
    ArchiveItemAction.FAILED -> "失败"
}

@Composable
private fun archiveBadgeColors(action: ArchiveItemAction): Pair<Color, Color> = when (action) {
    ArchiveItemAction.CREATED ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    ArchiveItemAction.UPDATED ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ArchiveItemAction.SEGMENTS_UPDATED ->
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    ArchiveItemAction.SKIPPED ->
        MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    ArchiveItemAction.FAILED ->
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
}

private fun archiveActionIcon(action: ArchiveItemAction): ImageVector = when (action) {
    ArchiveItemAction.FAILED -> Icons.Rounded.ErrorOutline
    ArchiveItemAction.SKIPPED -> Icons.Rounded.Info
    else -> Icons.Rounded.CheckCircle
}

/** 解析错误行（旧格式中无法识别的单条条目）。 */
@Composable
fun ArchiveParseErrorRow(
    error: ArchiveParseError,
    modifier: Modifier = Modifier,
) {
    ArchiveRowSurface(ArchiveItemAction.FAILED, modifier) {
        Text(
            text = error.source.ifBlank { "未知条目" },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = error.message,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** 计划动作 / 导入结果徽章。 */
@Composable
private fun ArchiveActionBadge(
    action: ArchiveItemAction,
    modifier: Modifier = Modifier,
) {
    val (container, content) = archiveBadgeColors(action)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = container,
    ) {
        Text(
            text = archiveActionLabel(action),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
        )
    }
}
