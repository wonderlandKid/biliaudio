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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 空歌词行（纯音乐分行）的占位文案。 */
internal const val EMPTY_LINE_PLACEHOLDER = "· · ·"

internal val EMPHASIZED_LYRIC_WEIGHT = FontWeight.ExtraBold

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
    val emphasized = !isSynced || when (line) {
        is LyricItem.NormalLyric -> isActive
        is LyricItem.WordsLyric -> isPast
    }
    val mainStyle = MaterialTheme.typography.titleLarge.copy(
        fontWeight = if (emphasized) EMPHASIZED_LYRIC_WEIGHT else FontWeight.Normal,
    )
    val mainColor = if (emphasized) colorScheme.onSurface else colorScheme.onSurfaceVariant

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
                        text = buildProgressWordsText(
                            line = line,
                            currentTimeMs = time,
                            sungColor = colorScheme.onSurface,
                            unsungColor = colorScheme.onSurfaceVariant,
                        ),
                        style = mainStyle,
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

/** 逐字行只在字词结束后切换到强调状态。 */
private fun buildProgressWordsText(
    line: LyricItem.WordsLyric,
    currentTimeMs: Long,
    sungColor: Color,
    unsungColor: Color,
): AnnotatedString = buildAnnotatedString {
    line.words.forEach { word ->
        val sung = currentTimeMs >= word.endTime
        withStyle(
            SpanStyle(
                color = if (sung) sungColor else unsungColor,
                fontWeight = if (sung) EMPHASIZED_LYRIC_WEIGHT else FontWeight.Normal,
            ),
        ) {
            append(word.content)
        }
    }
}
