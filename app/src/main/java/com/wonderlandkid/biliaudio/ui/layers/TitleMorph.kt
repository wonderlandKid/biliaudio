package com.wonderlandkid.biliaudio.ui.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * 曲名 overlay 的进度窗口与宽度余量。阈值集中在这里，避免散落在 composable 里。
 * 设计原因见 docs/DECISIONS.md D89（Step 1 / v0.78.1）。
 */
internal object TitleMorph {
    const val RideStart = 0.02f
    const val RideEnd = 0.06f
    const val SizeStart = 0.06f
    const val SizeEnd = 0.90f
    const val AlignStart = 0.80f
    const val AlignEnd = 0.90f
    const val RealAlphaStart = 0.90f
    const val RealAlphaEnd = 0.98f
    const val OverlayShow = 0.001f
    const val OverlayHide = 0.98f

    /** 测量宽度就是自然宽度；取整少 1px 会被 Compose 省略成「…」，所以留一点余量。 */
    const val WidthSlackPx = 8f
}

internal data class TitleMorphFrame(
    val top: Float,
    val sizeProgress: Float,
)

/**
 * 曲名 overlay 的三段路径：源 rect → 卡片顶边 + 留白 → 真实标题当前位置。
 *
 * 纯函数便于单测；不做 Compose/密度相关计算。
 */
internal fun titleMorphFrame(
    progress: Float,
    sourceTop: Float,
    sourceMargin: Float,
    endMargin: Float,
    surfaceTopPx: Float,
    realTitleTopPx: Float?,
): TitleMorphFrame {
    val ride = smoothStep(TitleMorph.RideStart, TitleMorph.RideEnd, progress)
    val cardRelativeTop = surfaceTopPx + sourceMargin +
        (endMargin - sourceMargin) * progress
    val followedTop = sourceTop + (cardRelativeTop - sourceTop) * ride
    val align = smoothStep(TitleMorph.AlignStart, TitleMorph.AlignEnd, progress)
    val top = if (realTitleTopPx != null) {
        followedTop + (realTitleTopPx - followedTop) * align
    } else {
        followedTop
    }
    val sizeProgress = if (realTitleTopPx != null) {
        ((progress - TitleMorph.SizeStart) /
            (TitleMorph.SizeEnd - TitleMorph.SizeStart)).coerceIn(0f, 1f)
    } else {
        0f
    }
    return TitleMorphFrame(top, sizeProgress)
}

/**
 * 曲名连续形变：rect 只提供 x/宽/高，[top] 由 [titleMorphFrame] 计算；
 * 字号/行高/字重/颜色插值。不使用 graphicsLayer scale（放大后文字会发虚）。
 */
@Composable
internal fun MorphingTitle(
    text: String,
    startRect: Rect,
    endRect: Rect,
    progress: Float,
    top: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val startStyle = MaterialTheme.typography.titleMedium
    val endStyle = MaterialTheme.typography.headlineLarge
    val startColor = MaterialTheme.colorScheme.onSurface
    val endColor = MaterialTheme.colorScheme.onSurface
    val startWeight = startStyle.fontWeight ?: FontWeight.Normal
    val endWeight = endStyle.fontWeight ?: FontWeight.Normal
    val rect = lerpRect(startRect, endRect, progress)
    val fontSize = lerpTextUnit(startStyle.fontSize, endStyle.fontSize, progress)
    val lineHeight = lerpTextUnit(startStyle.lineHeight, endStyle.lineHeight, progress)
    val letterSpacing = lerpTextUnit(startStyle.letterSpacing, endStyle.letterSpacing, progress)
    val weight = FontWeight(
        (startWeight.weight + (endWeight.weight - startWeight.weight) * progress)
            .roundToInt()
            .coerceIn(1, 1000),
    )
    Box(modifier = modifier) {
        Text(
            text = text,
            color = lerpColor(startColor, endColor, progress),
            style = startStyle.copy(
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = weight,
                letterSpacing = letterSpacing,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), top.roundToInt()) }
                .size(
                    with(density) { (rect.width + TitleMorph.WidthSlackPx).toDp() },
                    with(density) { rect.height.toDp() },
                )
                .clipToBounds(),
        )
    }
}

private fun lerpTextUnit(start: TextUnit, end: TextUnit, progress: Float): TextUnit {
    val startValue = if (start.isSpecified) start.value else 0f
    val endValue = if (end.isSpecified) end.value else 0f
    return (startValue + (endValue - startValue) * progress).sp
}
