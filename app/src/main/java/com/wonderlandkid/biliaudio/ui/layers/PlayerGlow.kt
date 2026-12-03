package com.wonderlandkid.biliaudio.ui.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.translate
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun PlayerGlow(isMoving: Boolean, opacity: Float, modifier: Modifier = Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(isMoving) {
        var previous = withFrameNanos { it }
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale == 0f) {
            speed = 0f
            return@LaunchedEffect
        }
        val target = if (isMoving) 1f else 0f
        val initial = speed
        if (!isMoving && initial == 0f) return@LaunchedEffect
        val duration = if (isMoving) BiliMotion.PlayerGlowStartMs else BiliMotion.PlayerGlowStopMs
        val start = previous
        Diag.log(DiagTag.SURFACE, "glow moving=$isMoving")
        while (isMoving || speed > 0f) {
            withFrameNanos { now ->
                val elapsedMs = (now - start) / 1_000_000f
                val frameMs = (now - previous) / 1_000_000f
                previous = now
                val fraction = (elapsedMs / (duration * scale)).coerceIn(0f, 1f)
                val eased = BiliMotion.Emphasized.transform(fraction)
                // 积分当前速度，暂停或快速续播都从当前光斑位置接续。
                val nextSpeed = initial + (target - initial) * eased
                phase = (phase + frameMs * (speed + nextSpeed) * 0.5f / (BiliMotion.PlayerGlowOrbitMs * scale)) % 1f
                speed = nextSpeed
            }
        }
    }

    Box(
        modifier.drawWithCache {
            val radius = size.maxDimension * 0.63f
            if (radius <= 0f) return@drawWithCache onDrawBehind {}
            val primary = colors.primary.copy(alpha = 0.18f)
            val tertiary = colors.tertiary.copy(alpha = 0.19f)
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
