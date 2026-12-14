package com.wonderlandkid.biliaudio.ui.player.lyrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 空歌词行（纯音乐分行）的占位文案。 */
internal const val EMPTY_LINE_PLACEHOLDER = "· · ·"

private const val INACTIVE_LINE_ALPHA = 0.80f

private val MainLyricBoldStroke = 0.9.dp
private val TranslationBoldStroke = 0.45.dp

@Composable
internal fun LyricLineRow(
    line: LyricItem,
    currentTimeState: State<Long>?,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val hasWordTiming = line is LyricItem.WordsLyric && line.words.isNotEmpty()
    val mainStyle = MaterialTheme.typography.titleLarge.copy(
        // 固定字重保证切行只变强调绘制，不重新换行。
        fontWeight = FontWeight.Normal,
    )
    val highlight = if (isActive) {
        Modifier
            .drawBehind {
                val markerWidth = 3.dp.toPx()
                val inset = Spacing.xs.toPx()
                val top = Spacing.sm.toPx()
                val left = if (layoutDirection == LayoutDirection.Ltr) inset else size.width - inset - markerWidth
                drawRoundRect(
                    color = colors.primary,
                    topLeft = Offset(left, top),
                    size = Size(markerWidth, (size.height - 2 * top).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(markerWidth / 2),
                )
            }
            .semantics { stateDescription = "当前歌词" }
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(highlight)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalAlignment = Alignment.Start,
    ) {
        val text = when (line) {
            is LyricItem.NormalLyric -> line.content
            is LyricItem.WordsLyric -> line.getSentenceContent()
        }.ifBlank { EMPTY_LINE_PLACEHOLDER }
        val timedWords = (line as? LyricItem.WordsLyric)?.takeIf {
            hasWordTiming && isActive && currentTimeState != null
        }
        LyricTextBlock(
            text = text,
            style = mainStyle,
            color = colors.onSurface,
            emphasized = isActive,
            strokeWidth = MainLyricBoldStroke,
            words = timedWords,
            time = if (timedWords != null) currentTimeState else null,
        )
        line.preferredTranslation()?.let { translation ->
            Spacer(Modifier.height(Spacing.xxs))
            LyricTextBlock(
                text = translation,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                ),
                color = colors.onSurface,
                emphasized = isActive,
                strokeWidth = TranslationBoldStroke,
            )
        }
    }
}

@Composable
private fun LyricTextBlock(
    text: String,
    style: TextStyle,
    color: Color,
    emphasized: Boolean,
    strokeWidth: Dp,
    words: LyricItem.WordsLyric? = null,
    time: State<Long>? = null,
) {
    val layoutState = remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }
    val drawModifier = if (emphasized) {
        Modifier.drawWithCache {
            val layout = layoutState.value
            val measuredWords = if (layout != null && words != null) {
                measureLyricWords(text, words.words, layout)
            } else {
                emptyList()
            }
            val filled = Path()
            val boldStroke = Stroke(width = strokeWidth.toPx(), join = StrokeJoin.Round)
            onDrawWithContent {
                drawContent()
                if (layout == null) return@onDrawWithContent
                val fullLine = words == null || measuredWords.isEmpty() || time == null
                if (fullLine) {
                    drawText(layout, color = color)
                    drawText(layout, color = color, drawStyle = boldStroke)
                    return@onDrawWithContent
                }
                // 已唱笔画复用同一套字形与换行。播放时间只改变裁切区域。
                val now = time.value
                filled.reset()
                for (word in measuredWords) {
                    var remaining = word.width * lyricWordProgress(word.startMs, word.endMs, now)
                    for (run in word.runs) {
                        if (remaining <= 0f) break
                        val bounds = run.bounds
                        if (remaining >= bounds.width) {
                            filled.addRect(bounds)
                            remaining -= bounds.width
                            continue
                        }
                        val sungBounds = if (run.rightToLeft) {
                            Rect(bounds.right - remaining, bounds.top, bounds.right, bounds.bottom)
                        } else {
                            Rect(bounds.left, bounds.top, bounds.left + remaining, bounds.bottom)
                        }
                        filled.addRect(sungBounds)
                        break
                    }
                }
                if (!filled.isEmpty) {
                    clipPath(filled) {
                        drawText(layout, color = color)
                        drawText(layout, color = color, drawStyle = boldStroke)
                    }
                }
            }
        }
    } else {
        Modifier
    }
    Text(
        text = text,
        style = style,
        color = color.copy(alpha = INACTIVE_LINE_ALPHA),
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layoutState.value = it },
        modifier = drawModifier,
    )
}

private data class LyricRun(val bounds: Rect, val rightToLeft: Boolean)

private data class MeasuredLyricWord(val startMs: Long, val endMs: Long, val runs: List<LyricRun>) {
    val width = runs.fold(0f) { sum, run -> sum + run.bounds.width }
}

private fun measureLyricWords(
    text: String,
    words: List<LyricItem.WordsLyric.WordWithTiming>,
    layout: TextLayoutResult,
): List<MeasuredLyricWord> {
    var cursor = 0
    return words.mapNotNull { word ->
        val token = word.content.trim()
        if (token.isEmpty()) return@mapNotNull null
        val start = text.indexOf(token, startIndex = cursor)
        if (start < 0) return@mapNotNull null
        cursor = start + token.length
        val runs = mutableListOf<LyricRun>()
        var lastLine = -1
        for (offset in start until cursor) {
            val bounds = layout.getBoundingBox(offset)
            if (bounds.width <= 0f) continue
            val line = layout.getLineForOffset(offset)
            val rtl = layout.getBidiRunDirection(offset) == ResolvedTextDirection.Rtl
            val previous = runs.lastOrNull()
            if (line == lastLine && previous != null && previous.rightToLeft == rtl) {
                runs[runs.lastIndex] = LyricRun(
                    Rect(
                        minOf(previous.bounds.left, bounds.left),
                        minOf(previous.bounds.top, bounds.top),
                        maxOf(previous.bounds.right, bounds.right),
                        maxOf(previous.bounds.bottom, bounds.bottom),
                    ),
                    rightToLeft = rtl,
                )
            } else {
                runs += LyricRun(bounds, rightToLeft = rtl)
            }
            lastLine = line
        }
        MeasuredLyricWord(word.startTime, word.endTime, runs).takeIf { it.width > 0f }
    }
}

internal fun lyricWordProgress(startMs: Long, endMs: Long, timeMs: Long): Float = when {
    timeMs < startMs -> 0f
    timeMs >= endMs -> 1f
    else -> ((timeMs - startMs).toDouble() / (endMs - startMs)).toFloat()
}
