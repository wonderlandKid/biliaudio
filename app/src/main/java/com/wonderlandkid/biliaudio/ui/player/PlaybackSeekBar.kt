package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 播放进度条：M3 Expressive 波浪轨道（v0.65.0 起替换普通 Slider）。
 *
 * `LinearWavyProgressIndicator` 自身不可拖动，这里用一个统一的 pointerInput 手势同时处理
 * 「点按 seek」和「拖拽 seek」——分成两个 pointerInput 会互相吞掉 down 事件，导致点按失效。
 * 轨道宽度使用像素，波浪振幅使用 0 到 1 的比例。
 */
@Composable
internal fun PlaybackSeekBar(
    trackUid: String?,
    onPreview: (Long?) -> Unit,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    isAnimating: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val strokeWidth = with(LocalDensity.current) { 7.dp.toPx() }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val seekGesture = if (enabled && durationMs > 0) {
        Modifier.pointerInput(trackUid, durationMs, rtl) {
            fun update(x: Float): Long {
                val value = seekFraction(x, size.width, rtl)
                val target = (value.toDouble() * durationMs).toLong()
                onPreview(target)
                return target
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                try {
                    update(down.position.x)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val target = update(change.position.x)
                        change.consume()
                        if (!change.pressed) {
                            onSeek(target)
                            break
                        }
                    }
                } finally {
                    onPreview(null)
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs)
            .height(40.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
            .then(seekGesture),
        contentAlignment = Alignment.CenterStart,
    ) {
        LinearWavyProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            stroke = Stroke(width = strokeWidth),
            trackStroke = Stroke(width = strokeWidth),
            // 暂停时只收振幅（平滑摊平）。不要动 waveSpeed：库内部会把它动画化，
            // 切换时会先“转向”再慢慢停下，很突兀（v0.71.0 实测）。
            amplitude = { if (isAnimating) 1f else 0f },
            wavelength = 26.dp,
        )
    }
}

internal fun seekFraction(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val distance = if (rtl) width - x else x
    return (distance / width).coerceIn(0f, 1f)
}
