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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 空歌词行（纯音乐分行）的占位文案。 */
internal const val EMPTY_LINE_PLACEHOLDER = "· · ·"

private const val UPCOMING_LINE_ALPHA = 0.80f
private const val UNSUNG_WORD_ALPHA = 0.82f
private const val PAST_LINE_ALPHA = 0.90f

@Composable
internal fun LyricLineRow(
    line: LyricItem,
    currentTimeState: State<Long>?,
    isActive: Boolean,
    isPast: Boolean,
    isSynced: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val mainStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
    val mainColor = colorScheme.onSurface.copy(
        alpha = when {
            !isSynced || isActive -> 1f
            isPast -> PAST_LINE_ALPHA
            else -> UPCOMING_LINE_ALPHA
        },
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isSynced, onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalAlignment = Alignment.Start,
    ) {
        when (line) {
            is LyricItem.NormalLyric -> {
                Text(
                    text = line.content.ifBlank { EMPTY_LINE_PLACEHOLDER },
                    style = mainStyle,
                    color = mainColor,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis,
                )
                line.preferredTranslation()?.let { translation ->
                    TranslationLine(
                        text = translation,
                        isActive = isActive,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            is LyricItem.WordsLyric -> {
                if (isActive && isSynced && currentTimeState != null && line.words.isNotEmpty()) {
                    FillingLyricText(
                        line = line,
                        time = currentTimeState,
                        style = mainStyle,
                        color = colorScheme.onSurface,
                    )
                } else {
                    Text(
                        text = line.getSentenceContent().ifBlank { EMPTY_LINE_PLACEHOLDER },
                        style = mainStyle,
                        color = mainColor,
                        textAlign = TextAlign.Start,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val translation = line.preferredTranslation()
                if (translation != null) {
                    TranslationLine(
                        text = translation,
                        isActive = isActive,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

/** 翻译行：主行下方小一号、低对比度。 */
@Composable
private fun TranslationLine(
    text: String,
    isActive: Boolean,
    style: TextStyle,
) {
    Spacer(Modifier.height(Spacing.xxs))
    Text(
        text = text,
        style = style.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface.copy(
            alpha = if (isActive) PAST_LINE_ALPHA else UPCOMING_LINE_ALPHA,
        ),
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun FillingLyricText(
    line: LyricItem.WordsLyric,
    time: State<Long>,
    style: TextStyle,
    color: Color,
) {
    val text = line.getSentenceContent()
    val layoutState = remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        style = style,
        color = color.copy(alpha = UNSUNG_WORD_ALPHA),
        textAlign = TextAlign.Start,
        onTextLayout = { layoutState.value = it },
        modifier = Modifier.drawWithCache {
            val layout = layoutState.value
            val words = layout?.let { measureLyricWords(text, line.words, it) }.orEmpty()
            val filled = Path()
            val edgeWidth = 2.dp.toPx()
            onDrawWithContent {
                drawContent()
                if (layout == null || words.isEmpty()) return@onDrawWithContent

                // 字形位置只在排版变化时计算。时间只驱动绘制，换行和字重保持稳定。
                val now = time.value
                filled.reset()
                for (word in words) {
                    var remaining = word.width * lyricWordProgress(word.startMs, word.endMs, now)
                    for (run in word.runs) {
                        if (remaining <= 0f) break
                        val bounds = run.bounds
                        if (remaining >= bounds.width) {
                            filled.addRect(bounds)
                            remaining -= bounds.width
                            continue
                        }
                        val edge = minOf(edgeWidth, remaining, bounds.width - remaining)
                        val solidWidth = remaining - edge
                        val softWidth = 2 * edge
                        if (run.rightToLeft) {
                            val solidLeft = bounds.right - solidWidth
                            val softLeft = solidLeft - softWidth
                            filled.addRect(Rect(solidLeft, bounds.top, bounds.right, bounds.bottom))
                            if (softWidth > 0f) {
                                clipRect(softLeft, bounds.top, solidLeft, bounds.bottom) {
                                    drawText(layout, Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color), softLeft, solidLeft))
                                }
                            }
                        } else {
                            val solidRight = bounds.left + solidWidth
                            val softRight = solidRight + softWidth
                            filled.addRect(Rect(bounds.left, bounds.top, solidRight, bounds.bottom))
                            if (softWidth > 0f) {
                                clipRect(solidRight, bounds.top, softRight, bounds.bottom) {
                                    drawText(layout, Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), solidRight, softRight))
                                }
                            }
                        }
                        break
                    }
                }
                if (!filled.isEmpty) clipPath(filled) { drawText(layout, color = color) }
            }
        },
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
