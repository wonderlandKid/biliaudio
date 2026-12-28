package com.wonderlandkid.biliaudio.ui.player

import android.content.Context
import android.graphics.PathMeasure
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.progressSemantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.BiliChoiceButtons
import com.wonderlandkid.biliaudio.ui.components.BiliOptionRow
import com.wonderlandkid.biliaudio.ui.settings.SettingsOptionsCard
import com.wonderlandkid.biliaudio.ui.settings.SettingsPadded
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing

private enum class MiniStyle(val label: String) {
    FILL("主题色浸染"),
    BOTH("双向轮廓"),
    COVER("封面环绕"),
    LIQUID("液态玻璃浸染"),
    LINE("底部细线"),
    NONE("无"),
}

private var choice by mutableStateOf<MiniStyle?>(null)
private var preview by mutableStateOf<Float?>(null)

@Composable
private fun currentStyle(): MiniStyle {
    val context = LocalContext.current
    return choice ?: remember(context) {
        val saved = context.getSharedPreferences("mini_lab", Context.MODE_PRIVATE).getString("style", null)
        MiniStyle.entries.firstOrNull { it.name == saved } ?: MiniStyle.LINE
    }
}

internal fun LazyListScope.miniProgressOptions() {
    item(key = "mini_progress", contentType = "mini_progress") {
        val context = LocalContext.current
        val selected = currentStyle()
        DisposableEffect(Unit) { onDispose { preview = null } }
        SettingsPadded {
            SettingsOptionsCard(Icons.Rounded.LinearScale, "迷你条进度", "先选一首歌。固定预览只改变显示，不跳转播放。") {
                val samples = listOf(null, 0.25f, 0.5f, 1f)
                BiliChoiceButtons(listOf("实时", "25%", "50%", "100%"), samples.indexOf(preview),
                    { preview = samples[it] }, Modifier.padding(horizontal = Spacing.lg))
                MiniStyle.entries.forEach { style ->
                    BiliOptionRow(style.label, Icons.Rounded.GraphicEq, selected = selected == style, onClick = {
                        choice = style
                        context.getSharedPreferences("mini_lab", Context.MODE_PRIVATE).edit().putString("style", style.name).apply()
                    })
                }
            }
        }
    }
}

@Composable
internal fun MiniProgress(fraction: Float, modifier: Modifier) {
    val style = currentStyle()
    if (style == MiniStyle.NONE) return
    val value = preview ?: fraction
    if (style == MiniStyle.LINE) return MiniProgressLine(value, modifier)
    val color = MaterialTheme.colorScheme.primary
    val glass = MaterialTheme.colorScheme.surface
    val progress = rememberUpdatedState(value)
    val paint = remember(style, color, glass) {
        Modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val stroke = 1.5.dp.toPx()
            val inset = stroke / 2
            val pen = Stroke(stroke, cap = StrokeCap.Round)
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
            val band = 10.dp.toPx()
            onDrawBehind {
                val f = progress.value
                if (f <= 0f) return@onDrawBehind
                val x = w * f
                when (style) {
                    MiniStyle.FILL -> {
                        drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent),
                            x - band * (1 - f), x + band * f))
                    }
                    MiniStyle.LIQUID -> {
                        val edge = Path()
                        edge.moveTo(0f, 0f)
                        edge.lineTo(x, 0f)
                        edge.quadraticTo(x + minOf(band * 2, x, w - x), h / 2, x, h)
                        edge.lineTo(0f, h)
                        edge.close()
                        drawPath(edge, Brush.verticalGradient(listOf(color.copy(alpha = 0.24f),
                            color.copy(alpha = 0.10f), color.copy(alpha = 0.20f))))
                        drawPath(edge, glass.copy(alpha = 0.8f), style = pen)
                    }
                    else -> {
                        segment.rewind()
                        if (!measure.getSegment(0f, measure.length * f, segment, true)) return@onDrawBehind
                        drawPath(path, color.copy(alpha = 0.82f), style = pen)
                        if (dual) scale(1f, -1f) { drawPath(path, color.copy(alpha = 0.82f), style = pen) }
                    }
                }
            }
        }
    }
    Spacer(modifier.progressSemantics(value).then(paint))
}
