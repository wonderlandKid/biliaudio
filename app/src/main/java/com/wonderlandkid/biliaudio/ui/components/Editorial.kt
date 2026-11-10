package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 编辑式排版组件（Editorial）。
 *
 * 这一组组件的目标：**不用卡片也能建立清晰层次**——
 * overline 小字距标签 + 衬线大标题 + 细分隔线 + 留白。
 */

/** 英文/拼音风格的 overline 标签（区块上方的小字）。 */
@Composable
fun Overline(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalBiliExtras.current.textTertiary,
) {
    Text(
        text = text,
        style = BiliType.overline,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** 细分隔线（列表/区块之间）；比 M3 Divider 更轻。 */
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = LocalBiliExtras.current.hairline,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

/** 带两侧留白的细分隔线（播放队列 / 曲目列表内）。 */
@Composable
fun InsetHairline(
    modifier: Modifier = Modifier,
    startInset: Int = 16,
    endInset: Int = 16,
) {
    Hairline(
        modifier = modifier.padding(
            start = BiliLayout.pageHorizontal + startInset.dp - 16.dp,
            end = BiliLayout.pageHorizontal + endInset.dp - 16.dp,
        ),
    )
}

/**
 * 编辑式区块标题。
 *
 * 结构：`OVERLINE`（可选）→ 衬线大标题 → 副标题（可选）→ 右侧操作（可选）。
 * 不使用卡片容器、不使用 M3 的 tonal surface。
 */
@Composable
fun EditorialSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    overline: String? = null,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = BiliLayout.pageHorizontal,
                end = BiliLayout.pageHorizontal,
                top = BiliLayout.sectionHeaderVertical,
                bottom = Spacing.md,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                if (overline != null) {
                    Overline(text = overline)
                    Spacer(Modifier.height(Spacing.xs))
                }
                Text(
                    text = title,
                    style = BiliType.sectionTitle,
                    color = extras.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = extras.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            action?.invoke()
        }
    }
}

/** 世界音乐榜单式的大序号（01 / 02 …）。 */
@Composable
fun IndexNumber(
    index: Int,
    modifier: Modifier = Modifier,
    color: Color = LocalBiliExtras.current.textTertiary,
) {
    Text(
        text = (index + 1).toString().padStart(2, '0'),
        style = BiliType.trackIndex,
        color = color,
        modifier = modifier,
    )
}

/** 元信息行：`2024 · 13 首 · 59:25`（用 · 连接，不用胶囊 chip）。 */
@Composable
fun MetaLine(
    parts: List<String>,
    modifier: Modifier = Modifier,
    color: Color = LocalBiliExtras.current.textSecondary,
) {
    Text(
        text = parts.filter { it.isNotBlank() }.joinToString("  ·  "),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * 编辑式封面墙单元：封面 + 双行标题，悬空在页面背景上（无卡片、无容器）。
 *
 * @param coverModel 封面模型（File / URL）
 * @param playing 播放中的封面显示底部强调线（可选）
 */
@Composable
fun EditorialArtworkItem(
    coverModel: Any?,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalBiliExtras.current.accent,
    isCurrent: Boolean = false,
) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick),
    ) {
        AlbumArtwork(
            url = coverModel,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 4.dp,
            elevation = com.wonderlandkid.biliaudio.ui.theme.BiliElevation.artwork,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = if (isCurrent) accent else extras.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extras.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 空状态的行内文字（编辑式：一行说明 + 文字操作）。 */
@Composable
fun EditorialEmptyRow(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = extras.textSecondary,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextAction(label = actionLabel, onClick = onAction)
        }
    }
}

/** 文字操作（无容器，仅字色与按压态）。 */
@Composable
fun TextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalBiliExtras.current.accent,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
    )
}

/** RowScope 版 overline 操作（区块标题右侧使用）。 */
@Composable
fun RowScope.EditorialHeaderAction(
    label: String,
    onClick: () -> Unit,
) {
    Spacer(Modifier.width(Spacing.sm))
    TextAction(label = label, onClick = onClick)
}
