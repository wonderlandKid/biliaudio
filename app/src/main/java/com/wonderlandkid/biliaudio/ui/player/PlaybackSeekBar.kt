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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 播放进度条：M3 Expressive 波浪轨道（v0.65.0 起替换普通 Slider）。
 *
 * `LinearWavyProgressIndicator` 自身不可拖动，这里用一个统一的 pointerInput 手势同时处理
 * 「点按 seek」和「拖拽 seek」——分成两个 pointerInput 会互相吞掉 down 事件，导致点按失效。
 * 轨道/振幅用 dp 换算成 px（该 API 的 Stroke 是像素单位）。
 */
@Composable
internal fun PlaybackSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    isAnimating: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val actual = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    var dragging by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val fraction = if (isDragging) dragging else actual
    val density = LocalDensity.current
    val strokeWidth = with(density) { 7.dp.toPx() }
    val amplitude = with(density) { 4.dp.toPx() }

    val seekGesture = if (enabled) {
        Modifier.pointerInput(safeDuration) {
            fun fractionAt(x: Float) = (x / widthPx).coerceIn(0f, 1f)
            awaitEachGesture {
                val down = awaitFirstDown()
                isDragging = true
                try {
                    dragging = fractionAt(down.position.x)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dragging = fractionAt(change.position.x)
                        change.consume()
                    }
                    onSeek((dragging * safeDuration).toLong())
                } finally {
                    isDragging = false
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
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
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
            amplitude = { if (isAnimating) amplitude else 0f },
            wavelength = 26.dp,
        )
    }
}
