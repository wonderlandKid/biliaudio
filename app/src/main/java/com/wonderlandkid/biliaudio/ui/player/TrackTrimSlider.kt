package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.TrackTrim
import kotlin.math.roundToInt

internal const val TrackTrimIdleMs = 3_000L
internal val TrackTrimTouchWidth = 48.dp

@Composable
internal fun TrackTrimSlider(
    level: Int,
    onLevelChange: (Int) -> Unit,
    onTouchChanged: (Boolean) -> Unit,
) {
    val maxLevel = TrackTrim.MaxLevel
    val currentLevel by rememberUpdatedState(level)
    val changeLevel by rememberUpdatedState(onLevelChange)
    val changeTouch by rememberUpdatedState(onTouchChanged)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val inset = 9.dp
    Canvas(
        Modifier.size(width = TrackTrimTouchWidth, height = 144.dp)
            .semantics {
                contentDescription = "本曲音量微调"
                progressBarRangeInfo = ProgressBarRangeInfo(level.toFloat(), -maxLevel.toFloat()..maxLevel.toFloat(), 2 * maxLevel - 1)
                stateDescription = TrackTrim.gainLabel(level)
                setProgress { value ->
                    val next = value.roundToInt().coerceIn(-maxLevel, maxLevel)
                    if (next != level) onLevelChange(next)
                    true
                }
            }
            .pointerInput(haptics) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val edge = inset.toPx().coerceAtMost(size.height / 2f)
                    val travel = (size.height - 2 * edge).coerceAtLeast(1f)
                    var selected = currentLevel
                    fun select(y: Float, dragging: Boolean) {
                        val position = maxLevel * (1f - 2f * (y - edge) / travel)
                        val next = if (dragging) trackTrimDetent(position, selected)
                        else position.roundToInt().coerceIn(-maxLevel, maxLevel)
                        if (next != selected) {
                            selected = next
                            changeLevel(next)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }

                    down.consume()
                    changeTouch(true)
                    try {
                        select(down.position.y, dragging = false)
                        while (true) {
                            val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!touch.pressed) break
                            select(touch.position.y, dragging = true)
                            touch.consume()
                        }
                    } finally {
                        changeTouch(false)
                    }
                }
            },
    ) {
        val edge = inset.toPx().coerceAtMost(size.height / 2f)
        val travel = size.height - 2 * edge
        val axis = center.x
        val thumb = Offset(axis, edge + travel * (maxLevel - level) / (2 * maxLevel))
        val top = Offset(axis, edge)
        val bottom = Offset(axis, size.height - edge)
        val radius = inset.toPx()
        drawTrimTrack(colors, level, top, thumb, bottom)

        val tint = colors.onSurface
        // 对高斯软边取样，只绘制滑块本身，不捕获轨道或窗口内容。
        val softEdge = Brush.radialGradient(
            0f to tint.copy(alpha = 0.62f),
            0.52f to tint.copy(alpha = 0.61f),
            0.68f to tint.copy(alpha = 0.46f),
            0.81f to tint.copy(alpha = 0.20f),
            0.92f to tint.copy(alpha = 0.05f),
            1f to tint.copy(alpha = 0f),
            center = thumb,
            radius = radius,
        )
        drawCircle(softEdge, radius = radius, center = thumb)
    }
}

private fun DrawScope.drawTrimTrack(
    colors: ColorScheme,
    level: Int,
    top: Offset,
    thumb: Offset,
    bottom: Offset,
) {
    val maxLevel = TrackTrim.MaxLevel
    val trackWidth = 12.dp.toPx()
    drawLine(colors.surfaceVariant, top, bottom, trackWidth, StrokeCap.Round)
    drawLine(colors.primary, thumb, bottom, trackWidth, StrokeCap.Round)
    for (step in (-maxLevel + 1) until maxLevel) {
        val y = top.y + (bottom.y - top.y) * (maxLevel - step) / (2 * maxLevel)
        val color = if (step > level) colors.onSurfaceVariant else colors.onPrimary
        drawCircle(color.copy(alpha = 0.55f), 1.5.dp.toPx(), Offset(top.x, y))
    }
}

internal fun trackTrimDetent(position: Float, selected: Int): Int {
    // 反向时也要跨过档位中点和额外余量，避免停在两档之间来回跳动。
    val next = when {
        position > selected -> (position - 0.12f).roundToInt().coerceAtLeast(selected)
        position < selected -> (position + 0.12f).roundToInt().coerceAtMost(selected)
        else -> selected
    }
    return next.coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel)
}
