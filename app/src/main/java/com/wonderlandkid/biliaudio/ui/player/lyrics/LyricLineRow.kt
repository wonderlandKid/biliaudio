package com.wonderlandkid.biliaudio.ui.player.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 空歌词行（纯音乐分行）的占位文案。 */
internal const val EMPTY_LINE_PLACEHOLDER = "· · ·"

@Composable
internal fun LyricLineRow(
    line: LyricItem,
    currentTimeState: State<Long>?,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    browseProgress: State<Float>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val hasWordTiming = line is LyricItem.WordsLyric && line.words.isNotEmpty()
    val inactiveAlpha = lyricInactiveAlpha(colors.surface.luminance())
    val activeProgress = rememberLyricEmphasis(isActive)
    val zeroBrowse = remember { mutableStateOf(0f) }
    val browse = browseProgress ?: zeroBrowse
    // 字重固定：切行只变透明度/扫光，不触发重新换行。
    val mainStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
    val translationStyle = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal)
    val highlight = if (isActive) {
        Modifier.semantics { stateDescription = "当前歌词" }
    } else {
        Modifier
    }
    val mainActiveAlpha = if (hasWordTiming) LYRIC_WORD_UNSUNG_ALPHA else LYRIC_ACTIVE_ALPHA
    val fallbackMainAlpha = lyricTextAlpha(
        inactiveAlpha = inactiveAlpha,
        activeAlpha = mainActiveAlpha,
        activeProgress = if (isActive) 1f else 0f,
        browseProgress = 0f,
    )
    val fallbackTranslationAlpha = lyricTextAlpha(
        inactiveAlpha = inactiveAlpha,
        activeAlpha = LYRIC_ACTIVE_TRANSLATION_ALPHA,
        activeProgress = if (isActive) 1f else 0f,
        browseProgress = 0f,
    )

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
        LyricTextBlock(
            text = text,
            style = mainStyle,
            color = colors.onSurface,
            inactiveAlpha = inactiveAlpha,
            activeAlpha = mainActiveAlpha,
            activeProgress = activeProgress,
            browseProgress = browse,
            fallbackAlpha = fallbackMainAlpha,
            words = (line as? LyricItem.WordsLyric)?.takeIf { hasWordTiming },
            time = if (hasWordTiming) currentTimeState else null,
        )
        line.preferredTranslation()?.let { translation ->
            Spacer(Modifier.height(Spacing.xxs))
            LyricTextBlock(
                text = translation,
                style = translationStyle,
                color = colors.onSurface,
                inactiveAlpha = inactiveAlpha,
                activeAlpha = LYRIC_ACTIVE_TRANSLATION_ALPHA,
                activeProgress = activeProgress,
                browseProgress = browse,
                fallbackAlpha = fallbackTranslationAlpha,
            )
        }
    }
}

/** 当前行进入 200ms、退出 350ms；只驱动绘制态，不逐帧重组或重排。 */
@Composable
internal fun rememberLyricEmphasis(target: Boolean): State<Float> {
    val animatable = remember { Animatable(if (target) 1f else 0f) }
    LaunchedEffect(target) {
        val targetValue = if (target) 1f else 0f
        if (animatable.value == targetValue) return@LaunchedEffect
        animatable.animateTo(
            targetValue = targetValue,
            animationSpec = tween(
                durationMillis = if (target) BiliMotion.LyricsEnterMs else BiliMotion.LyricsExitMs,
                easing = BiliMotion.Emphasized,
            ),
        )
    }
    return remember(animatable) { animatable.asState() }
}

@Composable
private fun LyricTextBlock(
    text: String,
    style: TextStyle,
    color: Color,
    inactiveAlpha: Float,
    activeAlpha: Float,
    activeProgress: State<Float>,
    browseProgress: State<Float>,
    fallbackAlpha: Float,
    words: LyricItem.WordsLyric? = null,
    time: State<Long>? = null,
) {
    val layoutState = remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }
    val drawModifier = Modifier.drawWithCache {
        val layout = layoutState.value
        val measuredWords = if (layout != null && words != null) {
            measureLyricWords(text, words.words, layout)
        } else {
            emptyList()
        }
        val sweepWidthPx = lyricSweepWidthPx(
            fontSizePx = style.fontSize.toPx(),
            minPx = LYRIC_SWEEP_MIN_DP.dp.toPx(),
            maxPx = LYRIC_SWEEP_MAX_DP.dp.toPx(),
        )
        val filled = Path()
        val partials = ArrayList<PartialRun>(2)
        onDrawWithContent {
            if (layout == null) {
                drawContent()
                return@onDrawWithContent
            }
            val emphasis = activeProgress.value.coerceIn(0f, 1f)
            val browse = browseProgress.value.coerceIn(0f, 1f)
            val baseAlpha = lyricTextAlpha(
                inactiveAlpha = inactiveAlpha,
                activeAlpha = activeAlpha,
                activeProgress = emphasis,
                browseProgress = browse,
            )
            drawText(layout, color = color.copy(alpha = color.alpha * baseAlpha))
            if (words == null || emphasis <= 0f) return@onDrawWithContent

            val overlayColor = color.copy(alpha = color.alpha * emphasis)
            val now = time?.value
            if (now == null || measuredWords.isEmpty()) {
                drawText(layout, color = overlayColor)
                return@onDrawWithContent
            }

            // 已唱词复用同一布局裁切；只有当前词的一个 run 需要柔和渐变，不逐帧重排。
            filled.reset()
            var partialCount = 0
            for (word in measuredWords) {
                var remaining = word.width * lyricWordProgress(word.startMs, word.endMs, now)
                for (run in word.runs) {
                    if (remaining <= 0f) break
                    val bounds = run.bounds
                    if (remaining >= bounds.width) {
                        filled.addRect(bounds)
                        remaining -= bounds.width
                    } else {
                        val partial = partials.getOrNull(partialCount)
                            ?: PartialRun().also { partials += it }
                        partial.run = run
                        partial.progress = (remaining / bounds.width).coerceIn(0f, 1f)
                        partialCount++
                        remaining = 0f
                        break
                    }
                }
            }
            if (!filled.isEmpty) {
                clipPath(filled) { drawText(layout, color = overlayColor) }
            }
            for (i in 0 until partialCount) {
                val partial = partials[i]
                val run = partial.run ?: continue
                val bounds = run.bounds
                val gradient = lyricSweepGradient(
                    left = bounds.left,
                    right = bounds.right,
                    progress = partial.progress,
                    sweepWidthPx = sweepWidthPx,
                    rightToLeft = run.rightToLeft,
                )
                val centerY = (bounds.top + bounds.bottom) / 2f
                val brush = Brush.linearGradient(
                    colors = listOf(color.copy(alpha = 0f), overlayColor),
                    start = Offset(gradient.fromX, centerY),
                    end = Offset(gradient.toX, centerY),
                )
                clipRect(
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                ) {
                    drawText(layout, brush = brush)
                }
            }
        }
    }
    Text(
        text = text,
        style = style,
        color = color.copy(alpha = fallbackAlpha),
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layoutState.value = it },
        modifier = drawModifier,
    )
}

private class PartialRun {
    var run: LyricRun? = null
    var progress: Float = 0f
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
