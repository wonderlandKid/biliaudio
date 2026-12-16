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
import kotlin.math.roundToLong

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
    val backgroundLuminance = colors.surface.luminance()
    val inactiveAlpha = lyricInactiveAlpha(backgroundLuminance)
    val inactiveTranslationAlpha = lyricInactiveTranslationAlpha(backgroundLuminance)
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
        inactiveAlpha = inactiveTranslationAlpha,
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
                inactiveAlpha = inactiveTranslationAlpha,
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
        val chains = if (layout != null && words != null) {
            buildLyricSweepChains(
                measuredWords = measureLyricWords(text, words.words, layout),
                minBandPx = LYRIC_SWEEP_MIN_DP.dp.toPx(),
                maxBandPx = LYRIC_SWEEP_MAX_DP.dp.toPx(),
            )
        } else {
            emptyList()
        }
        val filledPath = Path()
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
            if (now == null || chains.isEmpty()) {
                drawText(layout, color = overlayColor)
                return@onDrawWithContent
            }

            // 已唱与正在扫光共用同一前景透明度和词块遮罩；渐变链在缓存阶段算好，绘制期不重排。
            filledPath.reset()
            val transparentOverlay = overlayColor.copy(alpha = 0f)
            for (index in chains.indices) {
                val chain = chains[index]
                if (now >= chain.endMs) {
                    filledPath.addPath(chain.clipPath)
                } else if (now > chain.startMs) {
                    val gradient = lyricSweepGradient(
                        frontX = chain.frontXAt(now),
                        sweepWidthPx = chain.bandWidthPx,
                        rightToLeft = chain.rightToLeft,
                    )
                    val brush = Brush.linearGradient(
                        colors = listOf(transparentOverlay, overlayColor),
                        start = Offset(gradient.fromX, 0f),
                        end = Offset(gradient.toX, 0f),
                    )
                    // layout 的 TextStyle 带未唱半透明色；显式 alpha=1f 避免 drawText(brush) 继承它导致词尾变暗后突变实心。
                    clipPath(chain.clipPath) {
                        drawText(layout, brush = brush, alpha = 1f)
                    }
                }
            }
            if (!filledPath.isEmpty) {
                clipPath(filledPath) { drawText(layout, color = overlayColor) }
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

private data class LyricRun(
    val bounds: Rect,
    val rightToLeft: Boolean,
    val line: Int,
)

private data class MeasuredLyricWord(
    val startMs: Long,
    val endMs: Long,
    val runs: List<LyricRun>,
) {
    val width = runs.fold(0f) { sum, run -> sum + run.bounds.width }
}

private class LyricSweepUnit(
    val bounds: Rect,
    val rightToLeft: Boolean,
    val line: Int,
    val startMs: Long,
    val endMs: Long,
    val wordWidthPx: Float,
) {
    var startFront = 0f
    var endFront = 0f
}

private class LyricSweepChain(
    val units: List<LyricSweepUnit>,
    val clipPath: Path,
    val startMs: Long,
    val endMs: Long,
    val rightToLeft: Boolean,
    val bandWidthPx: Float,
) {
    fun frontXAt(timeMs: Long): Float {
        var index = 0
        val last = units.lastIndex
        while (index < last && timeMs >= units[index].endMs) index++
        val unit = units[index]
        val duration = unit.endMs - unit.startMs
        val progress = if (duration > 0L) {
            ((timeMs - unit.startMs).toDouble() / duration).toFloat()
        } else {
            1f
        }
        return lyricSweepFront(unit.startFront, unit.endFront, progress)
    }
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
                    line = line,
                )
            } else {
                runs += LyricRun(bounds, rightToLeft = rtl, line = line)
            }
            lastLine = line
        }
        MeasuredLyricWord(word.startTime, word.endTime, runs).takeIf { it.width > 0f }
    }
}

/**
 * 把真实连续（时间首尾相接、同向同行的相邻词）合成一条扫光链，共用一条平滑移动的渐变带；
 * 停顿、换行、重叠或阅读方向变化会断开链，保持各自的停顿/跨行/RTL 行为。
 */
private fun buildLyricSweepChains(
    measuredWords: List<MeasuredLyricWord>,
    minBandPx: Float,
    maxBandPx: Float,
): List<LyricSweepChain> {
    if (measuredWords.isEmpty()) return emptyList()
    val units = ArrayList<LyricSweepUnit>(measuredWords.size)
    for (word in measuredWords) {
        val totalWidth = word.width
        if (totalWidth <= 0f) continue
        val duration = (word.endMs - word.startMs).coerceAtLeast(0L)
        var consumedWidth = 0f
        for (run in word.runs) {
            val runWidth = run.bounds.width
            if (runWidth <= 0f) continue
            val nextConsumed = consumedWidth + runWidth
            val unitStart = word.startMs + (duration * (consumedWidth / totalWidth)).roundToLong()
            val unitEnd = word.startMs + (duration * (nextConsumed / totalWidth)).roundToLong()
            units += LyricSweepUnit(
                bounds = run.bounds,
                rightToLeft = run.rightToLeft,
                line = run.line,
                startMs = unitStart,
                endMs = maxOf(unitEnd, unitStart),
                wordWidthPx = totalWidth,
            )
            consumedWidth = nextConsumed
        }
    }
    if (units.isEmpty()) return emptyList()
    val chains = ArrayList<LyricSweepChain>()
    var chainStart = 0
    while (chainStart < units.size) {
        var chainEnd = chainStart
        while (
            chainEnd + 1 < units.size &&
            isSameLyricChain(units[chainEnd], units[chainEnd + 1])
        ) {
            chainEnd++
        }
        chains += createLyricSweepChain(
            units = ArrayList(units.subList(chainStart, chainEnd + 1)),
            minBandPx = minBandPx,
            maxBandPx = maxBandPx,
        )
        chainStart = chainEnd + 1
    }
    return chains
}

private fun isSameLyricChain(previous: LyricSweepUnit, next: LyricSweepUnit): Boolean {
    if (previous.line != next.line || previous.rightToLeft != next.rightToLeft) return false
    if (!lyricSweepWordsAreContinuous(previous.endMs, next.startMs)) return false
    if (previous.endMs <= previous.startMs || next.endMs <= next.startMs) return false
    return if (previous.rightToLeft) {
        next.bounds.right <= previous.bounds.left + 0.5f
    } else {
        next.bounds.left >= previous.bounds.right - 0.5f
    }
}

private fun createLyricSweepChain(
    units: List<LyricSweepUnit>,
    minBandPx: Float,
    maxBandPx: Float,
): LyricSweepChain {
    val first = units.first()
    val last = units.last()
    val rightToLeft = first.rightToLeft
    val averageWordWidth = units.fold(0f) { acc, unit -> acc + unit.wordWidthPx } / units.size
    val bandWidthPx = lyricSweepWidthPx(averageWordWidth, minBandPx, maxBandPx)
    val halfBand = bandWidthPx / 2f
    val clipPath = Path().apply {
        for (unit in units) addRect(unit.bounds)
    }
    for (index in units.indices) {
        val unit = units[index]
        unit.startFront = if (index == 0) {
            if (rightToLeft) unit.bounds.right + halfBand else unit.bounds.left - halfBand
        } else {
            boundaryFront(units[index - 1], unit, rightToLeft)
        }
        unit.endFront = if (index == units.lastIndex) {
            if (rightToLeft) unit.bounds.left - halfBand else unit.bounds.right + halfBand
        } else {
            boundaryFront(unit, units[index + 1], rightToLeft)
        }
    }
    return LyricSweepChain(
        units = units,
        clipPath = clipPath,
        startMs = first.startMs,
        endMs = last.endMs,
        rightToLeft = rightToLeft,
        bandWidthPx = bandWidthPx,
    )
}

private fun boundaryFront(
    previous: LyricSweepUnit,
    next: LyricSweepUnit,
    rightToLeft: Boolean,
): Float = if (rightToLeft) {
    (previous.bounds.left + next.bounds.right) / 2f
} else {
    (previous.bounds.right + next.bounds.left) / 2f
}

internal fun lyricWordProgress(startMs: Long, endMs: Long, timeMs: Long): Float = when {
    timeMs < startMs -> 0f
    timeMs >= endMs -> 1f
    else -> ((timeMs - startMs).toDouble() / (endMs - startMs)).toFloat()
}
