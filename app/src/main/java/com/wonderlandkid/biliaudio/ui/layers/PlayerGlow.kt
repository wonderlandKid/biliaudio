package com.wonderlandkid.biliaudio.ui.layers

import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.CoverAppearance
import com.wonderlandkid.biliaudio.ui.theme.CoverGlowPalette
import com.wonderlandkid.biliaudio.ui.theme.LocalCoverAppearance
import com.wonderlandkid.biliaudio.ui.theme.meshColors
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first

@Composable
internal fun PlayerGlow(isMoving: Boolean, opacity: Float, modifier: Modifier = Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    val cover = LocalCoverAppearance.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val renderer = rememberMeshRenderer(cover)
    val mesh = renderer != null
    val moving = isMoving && opacity > 0f && (mesh || cover.lightGlow != null) &&
        lifecycle.isAtLeast(Lifecycle.State.STARTED)

    LaunchedEffect(moving, mesh) {
        val period = if (mesh) BiliMotion.MeshLoopMs else BiliMotion.PlayerGlowDriftLoopMs
        val motionScale = coroutineContext[MotionDurationScale]
        if (!moving) {
            Diag.log(DiagTag.SURFACE, "glow paused phase=${(phase * 1000).roundToInt()}")
            return@LaunchedEffect
        }
        Diag.log(DiagTag.SURFACE, "glow resume mesh=$mesh phase=${(phase * 1000).roundToInt()}")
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
                if (mesh && now - previous < BiliMotion.MeshFrameNs - 500_000L) return@withFrameNanos
                val frameMs = (now - previous) / 1_000_000f
                previous = now
                val elapsedMs = (now - startedAt) / 1_000_000f
                // 续播从旧位置平缓起步，暂停时结束协程并保留当前取样相位。
                val ramp = BiliMotion.Emphasized.transform(
                    (elapsedMs / (BiliMotion.PlayerGlowStartMs * scale)).coerceIn(0f, 1f),
                )
                phase = (phase + frameMs * ramp / (period * scale)) % 1f
            }
        }
    }

    CoverGlowBackground(cover, opacity, modifier, renderer = renderer, phase = { phase })
}

private typealias MeshRenderer = (Float, () -> Float) -> Modifier

@Composable
private fun rememberMeshRenderer(cover: CoverAppearance?): MeshRenderer? {
    val grid = cover?.grid
    val hardware = LocalView.current.isHardwareAccelerated
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(grid, dark, hardware) {
        if (Build.VERSION.SDK_INT >= 33 && grid != null && hardware) {
            meshRenderer(meshColors(grid, dark))
        } else null
    }
}

@Composable
internal fun CoverGlowBackground(
    cover: CoverAppearance?,
    opacity: Float,
    modifier: Modifier = Modifier,
    fadeEdges: Boolean = false,
    renderer: MeshRenderer? = rememberMeshRenderer(cover),
    phase: () -> Float = { 0f },
) {
    if (opacity <= 0f) return
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    Crossfade(
        targetState = cover to renderer,
        modifier = modifier,
        animationSpec = tween(BiliMotion.PaletteTransitionMs, easing = BiliMotion.EmphasizedDecelerate),
        label = "cover glow",
    ) { (appearance, mesh) ->
        val palette = if (dark) appearance?.darkGlow else appearance?.lightGlow
        val edge = surface.takeIf { fadeEdges }
        val background = when {
            mesh != null -> mesh(opacity, phase)
            palette != null -> Modifier.glowFields(palette, opacity, phase)
            else -> Modifier
        }
        Box(Modifier.fillMaxSize().fadePreview(edge).then(background))
    }
}

private fun Modifier.glowFields(
    palette: CoverGlowPalette,
    opacity: Float,
    phase: () -> Float,
): Modifier = drawWithCache {
    val radii = listOf(0.90f, 0.88f, 0.76f)
    val paints = palette.fields.mapIndexed { i, color ->
        Paint().apply {
            shader = RadialGradient(
                0f, 0f, radii[i], intArrayOf(color, color and 0x00ffffff),
                floatArrayOf(0.03f, 1f), Shader.TileMode.CLAMP,
            )
            alpha = ((if (i == 2) 0.70f else 0.94f) * opacity * 255).roundToInt()
        }
    }
    onDrawBehind {
        drawRect(Color(palette.base), alpha = opacity)
        val angle = phase() * (2 * PI).toFloat()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            // 色团半径可超过背景边缘，裁剪后才不会绕过预览淡出画进曲目区。
            native.clipRect(0f, 0f, size.width, size.height)
            native.scale(size.width, size.height)
            // 色场彼此穿过，且每层用不同的路径，不会将整片背景作为贴图平移。
            for (i in paints.indices) {
                val x = when (i) {
                    0 -> 0.50f - 0.43f * cos(angle)
                    1 -> 0.50f + 0.40f * cos(angle + 0.35f)
                    else -> 0.48f + 0.24f * sin(2 * angle + 0.2f)
                }
                val y = when (i) {
                    0 -> 0.42f + 0.26f * sin(angle + 0.35f)
                    1 -> 0.59f - 0.27f * sin(angle + 0.15f)
                    else -> 0.74f - 0.43f * sin(angle - 0.4f)
                }
                native.save()
                native.translate(x, y)
                native.drawCircle(0f, 0f, radii[i], paints[i])
                native.restore()
            }
            native.restore()
        }
    }
}

private fun Modifier.fadePreview(edgeColor: Color?): Modifier {
    if (edgeColor == null) return this
    return drawWithCache {
        val fade = edgeColor.let {
            Brush.verticalGradient(
                0f to it,
                0.14f to it.copy(alpha = 0f),
                0.63f to it.copy(alpha = 0f),
                0.82f to it.copy(alpha = 0.5f),
                1f to it,
            )
        }
        onDrawWithContent {
            drawContent()
            drawRect(fade)
        }
    }
}
