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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 空歌词行（纯音乐分行）的占位文案。 */
internal const val EMPTY_LINE_PLACEHOLDER = "· · ·"

private const val UNSUNG_ALPHA_ACTIVE = 0.55f
private const val UNSUNG_ALPHA_FUTURE = 0.45f
private const val PAST_LINE_ALPHA = 0.58f
private const val FILL_SOFT_EDGE = 0.04f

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
    val mainStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal)
    val mainColor = when {
        !isSynced -> colorScheme.onSurface
        isActive -> colorScheme.onSurface
        isPast -> colorScheme.onSurfaceVariant.copy(alpha = PAST_LINE_ALPHA)
        else -> colorScheme.onSurfaceVariant.copy(alpha = UNSUNG_ALPHA_FUTURE)
    }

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
                line.translation?.takeIf { it.isNotBlank() }?.let { translation ->
                    TranslationLine(
                        text = translation,
                        isActive = isActive,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            is LyricItem.WordsLyric -> {
                if (isActive && isSynced && currentTimeState != null && line.words.isNotEmpty()) {
                    // 仅当前行读取帧级时间 → 每帧只重组这一行。
                    val time = currentTimeState.value
                    Text(
                        text = line.words.joinToString(separator = "") { it.content },
                        style = mainStyle.copy(
                            brush = lineFillBrush(
                                line = line,
                                currentTimeMs = time,
                                sungColor = colorScheme.onSurface,
                                unsungColor = colorScheme.onSurfaceVariant.copy(alpha = UNSUNG_ALPHA_ACTIVE),
                            ),
                        ),
                        textAlign = TextAlign.Start,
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
                val translation = line.translation.firstOrNull { it.content.isNotBlank() }?.content
                if (!translation.isNullOrBlank()) {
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
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
            alpha = if (isActive) 0.85f else 0.55f,
        ),
        textAlign = TextAlign.Start,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 整行按字数估算填充位置，当前词内再按时间线性推进；边缘留一点柔化。 */
private fun lineFillBrush(
    line: LyricItem.WordsLyric,
    currentTimeMs: Long,
    sungColor: Color,
    unsungColor: Color,
): Brush {
    val fraction = lyricLineFillFraction(line, currentTimeMs)
    return when {
        fraction <= 0f -> SolidColor(unsungColor)
        fraction >= 1f -> SolidColor(sungColor)
        else -> {
            val start = (fraction - FILL_SOFT_EDGE).coerceAtLeast(0.001f)
            val end = (fraction + FILL_SOFT_EDGE).coerceAtMost(0.999f)
            Brush.horizontalGradient(
                0f to sungColor,
                start to sungColor,
                end to unsungColor,
                1f to unsungColor,
            )
        }
    }
}

/** 词内填充进度：开始前 0，结束后 1，中间线性推进。 */
internal fun wordFillProgress(startTime: Long, endTime: Long, currentTimeMs: Long): Float {
    if (endTime <= startTime) return if (currentTimeMs >= endTime) 1f else 0f
    return ((currentTimeMs - startTime).toFloat() / (endTime - startTime).toFloat()).coerceIn(0f, 1f)
}

/** 整行填充比例：按字数累计，词与词之间的空拍保持在上一个词的结束位置。 */
internal fun lyricLineFillFraction(line: LyricItem.WordsLyric, currentTimeMs: Long): Float {
    val total = line.words.sumOf { it.content.length }.coerceAtLeast(1)
    var filled = 0.0
    line.words.forEach { word ->
        filled += word.content.length * wordFillProgress(word.startTime, word.endTime, currentTimeMs)
    }
    return (filled / total).toFloat().coerceIn(0f, 1f)
}
