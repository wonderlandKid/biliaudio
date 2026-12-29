package com.wonderlandkid.biliaudio.ui.player

import android.graphics.PathMeasure
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.spectrum.MiniStyle
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@Composable
internal fun MiniProgress(playback: State<PlaybackState>, modifier: Modifier) {
    val style by rememberAppContainer().seekVisualization.miniStyle.collectAsStateWithLifecycle()
    if (style == MiniStyle.NONE) return
    val fraction = playback.value.let { playbackFraction(it.positionMs, it.trackDurationMs) }
    if (style == MiniStyle.LINE) return MiniProgressLine(fraction, modifier)
    val color = MaterialTheme.colorScheme.primary
    val glass = MaterialTheme.colorScheme.surface
    val progress = rememberUpdatedState(fraction)
    val paint = remember(style, color, glass) {
        Modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val stroke = 1.5.dp.toPx()
            val inset = stroke / 2
            val pen = Stroke(stroke, cap = StrokeCap.Round)
            val band = 10.dp.toPx()
            if (style == MiniStyle.FILL) {
                val tint = Brush.horizontalGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent), 0f, band)
                return@drawWithCache onDrawBehind {
                    val f = progress.value
                    if (f > 0f) translate(left = (w + band) * f - band) {
                        drawRect(tint, topLeft = Offset(-w, 0f), size = Size(w + band, h))
                    }
                }
            }
            if (style == MiniStyle.LIQUID) {
                val edge = Path()
                val tint = Brush.verticalGradient(listOf(color.copy(alpha = 0.24f),
                    color.copy(alpha = 0.10f), color.copy(alpha = 0.20f)))
                return@drawWithCache onDrawBehind {
                    val x = w * progress.value
                    if (x <= 0f) return@onDrawBehind
                    edge.rewind()
                    edge.moveTo(0f, 0f)
                    edge.lineTo(x, 0f)
                    edge.quadraticTo(x + minOf(band * 2, x, w - x), h / 2, x, h)
                    edge.lineTo(0f, h)
                    edge.close()
                    drawPath(edge, tint)
                    drawPath(edge, glass.copy(alpha = 0.8f), style = pen)
                }
            }
            val outline = android.graphics.Path()
            val radius = minOf(Dimens.cardCorner.toPx(), w / 2, h / 2) - inset
            val cover = BiliLayout.listCoverSize.toPx()
            val left = if (layoutDirection == LayoutDirection.Ltr) Spacing.sm.toPx() else w - Spacing.sm.toPx() - cover
            val dual = style == MiniStyle.BOTH
            when {
                dual -> {
                    // 只量上半圈，镜像到下半圈。两端保留圆角和侧面短直线。
                    val d = radius * 2
                    outline.moveTo(inset, h / 2)
                    outline.arcTo(inset, inset, inset + d, inset + d, 180f, 90f, false)
                    outline.arcTo(w - inset - d, inset, w - inset, inset + d, 270f, 90f, false)
                    outline.lineTo(w - inset, h / 2)
                }
                style == MiniStyle.COVER -> {
                    val pad = 3.dp.toPx()
                    val r = BiliLayout.listCoverCorner.toPx() + pad
                    outline.addRoundRect(left - pad, (h - cover) / 2 - pad, left + cover + pad,
                        (h + cover) / 2 + pad, r, r, android.graphics.Path.Direction.CW)
                }
                else -> Unit
            }
            val measure = PathMeasure(outline, false)
            val segment = android.graphics.Path()
            val path = segment.asComposePath()
            onDrawBehind {
                segment.rewind()
                if (!measure.getSegment(0f, measure.length * progress.value, segment, true)) return@onDrawBehind
                val ink = color.copy(alpha = 0.82f)
                drawPath(path, ink, style = pen)
                if (dual) scale(1f, -1f) { drawPath(path, ink, style = pen) }
            }
        }
    }
    Spacer(modifier.progressSemantics(fraction).then(paint))
}
