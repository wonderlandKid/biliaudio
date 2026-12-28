package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 通用分组卡片 / 分组条目模板（v0.22.0）。
 *
 * 背景、圆角、分组内边距、标题/副标题字体、点击区域统一在这里维护。
 * 新页面不要再手写 `Surface(shape=..., color=surfaceContainerHigh)`；形状取 `MaterialTheme.shapes.extraLarge`。
 *
 * 用法：
 * ```
 * BiliGroup(contentPadding = PaddingValues(0.dp)) {
 *     BiliGroupItem(title = "...", subtitle = "...", leading = {...}, onClick = {...})
 *     BiliGroupItem(...)
 * }
 * ```
 */
@Composable
fun BiliGroup(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .let { base ->
                if (onClick != null) {
                    base.clip(shape).clickable(enabled = enabled, onClick = onClick)
                } else {
                    base
                }
            },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * 分组内标准条目：leading + 标题/副标题 + trailing，整行可点击。
 * 只负责“行内排版”，不自己画卡片背景；通常放在 [BiliGroup] 内。
 */
@Composable
fun BiliGroupItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    titleMaxLines: Int = 1,
    titleColor: Color = Color.Unspecified,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val rowModifier = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(14.dp))
        .let { base ->
            if (onClick != null) {
                base.clickable(enabled = enabled, onClick = onClick)
            } else {
                base
            }
        }
        .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = BiliLayout.groupItemVertical)
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let {
            it()
            Spacer(Modifier.width(Spacing.md))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = titleColor,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.let {
            Spacer(Modifier.width(Spacing.sm))
            it()
        }
    }
}

/** 功能选项共用图标和文本布局，内容列表仍可直接使用 BiliGroupItem。 */
@Composable
fun BiliOptionRow(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    BiliGroupItem(
        title = title,
        subtitle = subtitle,
        titleMaxLines = 2,
        titleColor = if (selected == true) MaterialTheme.colorScheme.primary else Color.Unspecified,
        leading = optionIcon(icon, if (selected == false) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified),
        modifier = Modifier.heightIn(min = 48.dp).semantics {
            if (selected != null) {
                this.selected = selected
                role = Role.RadioButton
            }
        },
        onClick = onClick,
        enabled = enabled,
        trailing = if (selected == null) trailing else { { RadioButton(selected, onClick = null) } },
    )
}

fun optionIcon(icon: ImageVector, color: Color = Color.Unspecified): @Composable RowScope.() -> Unit = {
    Icon(icon, null, Modifier.size(BiliLayout.leadingIconSize),
        tint = color.takeOrElse { MaterialTheme.colorScheme.primary })
}

/** 打开子页面的整行入口。用于设置、功能卡片及带箭头的列表入口。 */
@Composable
fun BiliNavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: @Composable RowScope.() -> Unit,
    detail: String? = null,
    foregroundColor: Color = Color.Unspecified,
) {
    val secondaryColor = foregroundColor.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant }
    BiliGroupItem(
        title = title,
        subtitleColor = secondaryColor,
        subtitle = subtitle,
        modifier = modifier.heightIn(min = BiliLayout.navigationRowMinHeight),
        onClick = onClick,
        leading = leading,
        trailing = {
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = secondaryColor)
                Spacer(Modifier.width(Spacing.xs))
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = secondaryColor,
                modifier = Modifier.size(BiliLayout.navigationArrowSize),
            )
        },
    )
}

/** 设置/详情卡片统一首行：图标 + 标题 + 副标题 + 可选 trailing。 */
@Composable
fun BiliGroupHeader(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Spacing.md),
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(BiliLayout.leadingIconSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

/** 通用专辑列表行：封面 + 标题/艺术家 + 可选 trailing。 */
@Composable
fun BiliAlbumRow(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
) {
    BiliGroupItem(
        title = album.title,
        subtitle = album.artist,
        onClick = onClick,
        modifier = modifier,
        leading = {
            CoverImage(
                url = album.coverModel(),
                modifier = Modifier.size(BiliLayout.listCoverSize),
                cornerRadius = BiliLayout.listCoverCorner,
            )
        },
        trailing = if (trailingText != null) {
            {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            null
        },
    )
}

/** 分组外的小节标题（与 Settings 页 SectionTitle 同一视觉 token）。 */
@Composable
fun BiliGroupSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = Spacing.xs, top = Spacing.xs),
    )
}

/** 分组内分割线（需要时显式插入，避免每个 item 自己猜间距）。 */
@Composable
fun BiliGroupDivider() {
    Spacer(Modifier.height(Spacing.xxs))
    androidx.compose.material3.HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
    Spacer(Modifier.height(Spacing.xxs))
}
