package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.random.Random
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal val SeekBarHeight = 48.dp

// 装饰波形只依赖曲目和宽度，在线播放无需提前读取音频。
internal fun spectrumHeights(seed: Int, count: Int): FloatArray {
    val random = Random(seed)
    var envelope = 0.5f
    return FloatArray(count) { index ->
        if (index % 5 == 0) envelope = random.nextFloat()
        0.18f + (0.32f + 0.5f * envelope) * random.nextFloat()
    }
}

@Composable
internal fun PlaybackSeekBar(
    trackUid: String?,
    onPreview: (Long?) -> Unit,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val progress = rememberUpdatedState(fraction)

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

    val played = MaterialTheme.colorScheme.primary
    val remaining = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs)
            .height(SeekBarHeight)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
            .then(seekGesture)
            .drawWithCache {
                val count = (size.width / 5.dp.toPx()).toInt().coerceIn(1, 160)
                val pitch = size.width / count
                val radius = minOf(1.65.dp.toPx(), pitch * 0.34f)
                val mid = size.height / 2
                val bars = Path()
                spectrumHeights(trackUid.hashCode(), count).forEachIndexed { i, height ->
                    val x = (i + 0.5f) * pitch
                    val h = maxOf(radius, height * 16.dp.toPx())
                    bars.addRoundRect(RoundRect(x - radius, mid - h, x + radius, mid + h, radius, radius))
                }
                val cursor = 2.dp.toPx()
                // 进度只在绘制阶段读取，所有柱子共用一条路径。
                onDrawBehind {
                    scale(if (rtl) -1f else 1f, 1f) {
                        drawPath(bars, remaining)
                        if (durationMs > 0 && size.width > 0f) {
                            val x = size.width * progress.value
                            clipRect(right = x) { drawPath(bars, played) }
                            val left = (x - cursor).coerceIn(0f, maxOf(0f, size.width - cursor * 2))
                            drawRoundRect(
                                color = played,
                                topLeft = androidx.compose.ui.geometry.Offset(left, mid - 18.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(cursor * 2, 36.dp.toPx()),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cursor),
                            )
                        }
                    }
                }
            },
    )
}

internal fun seekFraction(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val distance = if (rtl) width - x else x
    return (distance / width).coerceIn(0f, 1f)
}
