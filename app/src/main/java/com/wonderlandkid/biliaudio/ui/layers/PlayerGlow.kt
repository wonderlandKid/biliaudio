package com.wonderlandkid.biliaudio.ui.layers

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.LocalCoverAppearance
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun PlayerGlow(isMoving: Boolean, opacity: Float, modifier: Modifier = Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    val cover = LocalCoverAppearance.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val moving = isMoving && opacity > 0f && cover.lightTexture != null &&
        lifecycle.isAtLeast(Lifecycle.State.STARTED)

    LaunchedEffect(moving) {
        val motionScale = coroutineContext[MotionDurationScale]
        if (!moving) {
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
                // 续播从旧位置平缓起步，暂停时结束协程并保留当前取样相位。
                val ramp = BiliMotion.Emphasized.transform(
                    (elapsedMs / (BiliMotion.PlayerGlowStartMs * scale)).coerceIn(0f, 1f),
                )
                phase = (phase + frameMs * ramp / (BiliMotion.PlayerGlowDriftLoopMs * scale)) % 1f
            }
        }
    }

    if (opacity <= 0f) return

    Crossfade(
        targetState = cover,
        modifier = modifier,
        animationSpec = tween(BiliMotion.PaletteTransitionMs, easing = BiliMotion.EmphasizedDecelerate),
        label = "cover glow",
    ) { appearance ->
        val texture = if (dark) appearance.darkTexture else appearance.lightTexture
        Box(
            Modifier.fillMaxSize().then(
                if (texture == null) Modifier else Modifier.glowTexture(texture, opacity) { phase },
            ),
        )
    }
}

private fun Modifier.glowTexture(bitmap: Bitmap, opacity: Float, phase: () -> Float): Modifier =
    drawWithCache {
        val bounds = RectF()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (opacity * 255).roundToInt() }
        onDrawBehind {
            val angle = phase() * (2 * PI).toFloat()
            val dx = size.width * (0.016f * sin(7 * angle) + 0.009f * sin(4 * angle + 0.7f))
            val dy = size.height * (0.014f * sin(5 * angle + 1.2f) + 0.008f * sin(9 * angle))
            // 缩放下限覆盖最大位移，整个背景漂移时四边也不会露底。
            val scale = 1.075f + 0.012f * sin(6 * angle + 0.5f)
            val overhangX = size.width * (scale - 1f) / 2
            val overhangY = size.height * (scale - 1f) / 2
            bounds.set(dx - overhangX, dy - overhangY, size.width + dx + overhangX, size.height + dy + overhangY)
            drawIntoCanvas { canvas -> canvas.nativeCanvas.drawBitmap(bitmap, null, bounds, paint) }
        }
    }
