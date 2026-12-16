package com.wonderlandkid.biliaudio.ui.player.lyrics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal const val LYRIC_RETURN_BUTTON_TEST_TAG = "lyric_return_current"
private const val LYRIC_RETURN_BUTTON_DESCRIPTION = "回到当前歌词"
private val LyricsActionMinTouch = 48.dp

/**
 * 歌词底部浮动控件层：来源/偏移固定在右下，回顾按钮在左下；
 * 宽度不足以同时放下两者时，把回顾按钮抬到来源/偏移上方，避免窄屏互相遮挡。
 */
@Composable
internal fun LyricsBottomControls(
    returnState: LyricReturnButtonState,
    onReturnClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
            if (returnState != LyricReturnButtonState.Hidden) {
                LyricReturnButton(state = returnState, onClick = onReturnClick)
            }
        },
    ) { measurables, constraints ->
        val horizontalPadding = Spacing.lg.roundToPx()
        val gap = Spacing.sm.roundToPx()
        val availableWidth = constraints.maxWidth
        val actionsPlaceable = measurables.first().measure(
            constraints.copy(
                minWidth = 0,
                minHeight = 0,
                maxWidth = (availableWidth - horizontalPadding * 2).coerceAtLeast(0),
            ),
        )
        val returnPlaceable = measurables.getOrNull(1)?.measure(
            Constraints(maxWidth = availableWidth, maxHeight = constraints.maxHeight),
        )
        val sameRow = returnPlaceable == null ||
            returnPlaceable.width + gap + actionsPlaceable.width <= availableWidth - horizontalPadding * 2
        val height = when {
            returnPlaceable == null -> actionsPlaceable.height + horizontalPadding
            sameRow -> maxOf(returnPlaceable.height, actionsPlaceable.height) + horizontalPadding
            else -> actionsPlaceable.height + gap + returnPlaceable.height + horizontalPadding
        }
        layout(availableWidth, height) {
            val actionsX = availableWidth - horizontalPadding - actionsPlaceable.width
            val actionsY = height - horizontalPadding - actionsPlaceable.height
            actionsPlaceable.place(actionsX, actionsY)
            if (returnPlaceable != null) {
                val returnY = if (sameRow) {
                    height - horizontalPadding - returnPlaceable.height
                } else {
                    actionsY - gap - returnPlaceable.height
                }
                returnPlaceable.place(horizontalPadding, returnY)
            }
        }
    }
}

@Composable
private fun LyricReturnButton(
    state: LyricReturnButtonState,
    onClick: () -> Unit,
) {
    val currentAbove = state == LyricReturnButtonState.CurrentAbove
    LyricsActionSurface(
        onClick = onClick,
        modifier = Modifier
            .testTag(LYRIC_RETURN_BUTTON_TEST_TAG),
        contentDescription = LYRIC_RETURN_BUTTON_DESCRIPTION,
    ) {
        Icon(
            imageVector = if (currentAbove) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * 歌词底部三个操作（回顾当前句 / 来源 / 偏移）共用的圆角矩形表面：
 * 主题形状、底色、阴影与最小 48dp 触控区统一在这里维护。
 */
@Composable
internal fun LyricsActionSurface(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .defaultMinSize(minWidth = LyricsActionMinTouch, minHeight = LyricsActionMinTouch)
            .semantics { this.contentDescription = contentDescription },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
