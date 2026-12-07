package com.wonderlandkid.biliaudio.ui.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun PlayerGlow(isMoving: Boolean, opacity: Float, modifier: Modifier = Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(isMoving) {
        val motionScale = coroutineContext[MotionDurationScale]
        if (!isMoving) {
            Diag.log(DiagTag.SURFACE, "glow paused phase=${(phase * 1000).roundToInt()}")
            return@LaunchedEffect
        }
        Diag.log(DiagTag.SURFACE, "glow resume phase=${(phase * 1000).roundToInt()}")
        var previous = withFrameNanos { it }
        var startedAt = previous
        while (true) {
            val scale = motionScale?.scaleFactor ?: 1f
            // 系统动画比例可能在播放状态不变时切换：0 时停止调度帧，等比例恢复后从当前相位续跑。
            if (scale <= 0f) {
                Diag.log(DiagTag.SURFACE, "glow static animations=off phase=${(phase * 1000).roundToInt()}")
                if (motionScale == null) return@LaunchedEffect
                snapshotFlow { motionScale.scaleFactor }.first { it > 0f }
                Diag.log(DiagTag.SURFACE, "glow resume animations=on phase=${(phase * 1000).roundToInt()}")
                previous = withFrameNanos { it }
                startedAt = previous
                continue
            }
            withFrameNanos { now ->
                val frameMs = (now - previous) / 1_000_000f
                previous = now
                val elapsedMs = (now - startedAt) / 1_000_000f
                // 续播只加速角速度，相位不从 0 重置；暂停时协程直接结束，光斑停在当前帧。
                val ramp = BiliMotion.Emphasized.transform(
                    (elapsedMs / (BiliMotion.PlayerGlowStartMs * scale)).coerceIn(0f, 1f),
                )
                phase = (phase + frameMs * ramp / (BiliMotion.PlayerGlowOrbitMs * scale)) % 1f
            }
        }
    }

    Box(
        modifier.drawWithCache {
            val radius = size.maxDimension * 0.63f
            if (radius <= 0f) return@drawWithCache onDrawBehind {}
            val primary = lerp(colors.surface, colors.primary, 0.50f).copy(alpha = 0.27f)
            val tertiary = lerp(colors.surface, colors.tertiary, 0.50f).copy(alpha = 0.29f)
            val first = Brush.radialGradient(listOf(primary, primary.copy(alpha = 0f)), Offset.Zero, radius)
            val second = Brush.radialGradient(listOf(tertiary, tertiary.copy(alpha = 0f)), Offset.Zero, radius)
            onDrawBehind {
                if (opacity <= 0f) return@onDrawBehind
                val angle = phase * (2 * PI).toFloat()
                translate(
                    size.width * (0.29f + 0.39f * cos(angle)),
                    size.height * (0.24f + 0.23f * sin(angle)),
                ) { drawCircle(first, radius, Offset.Zero, alpha = opacity) }
                translate(
                    size.width * (0.74f - 0.38f * sin(angle)),
                    size.height * (0.72f + 0.21f * cos(angle)),
                ) { drawCircle(second, radius, Offset.Zero, alpha = opacity) }
            }
        },
    )
}
