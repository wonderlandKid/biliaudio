package com.wonderlandkid.biliaudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.ui.player.lyrics.LyricLineRow
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LyricLineHighlightTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun currentMarkerMovesToTheWordSyncedLineBeforeItsFirstWordFills() {
        val activeLine = mutableIntStateOf(0)
        val dark = mutableStateOf(false)
        val frameTime = mutableStateOf(2_000L)
        val lines = listOf(
            LyricItem.NormalLyric("A long lyric that wraps", "第一句译文", 0L, "first"),
            LyricItem.WordsLyric(
                words = listOf(LyricItem.WordsLyric.WordWithTiming("Next", 2_000L, 2_800L)),
                translation = listOf(LyricItem.WordsLyric.Translation("逐字行译文", "zh")),
                startTime = 2_000L,
                endTime = 2_800L,
                key = "second",
            ),
        )
        compose.setContent {
            val colors = if (dark.value) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                    Column(Modifier.width(176.dp).background(colors.surface)) {
                        lines.forEachIndexed { index, line ->
                            LyricLineRow(
                                line = line,
                                currentTimeState = frameTime,
                                isActive = index == activeLine.intValue,
                                onClick = {},
                                modifier = Modifier.testTag(line.key),
                            )
                        }
                    }
                }
            }
        }

        val current = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前歌词")
        val inactive = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)
        for (isDark in listOf(false, true)) {
            val colors = if (isDark) darkColorScheme() else lightColorScheme()
            compose.runOnIdle {
                dark.value = isDark
                activeLine.intValue = 0
            }
            compose.onNodeWithTag("first").assert(current)
            compose.onNodeWithTag("second").assert(inactive)
            assertMarkerColor("first", colors.primary.toArgb())
            assertMarkerColor("second", colors.surface.toArgb())

            compose.runOnIdle { activeLine.intValue = 1 }
            compose.onNodeWithTag("first").assert(inactive)
            compose.onNodeWithTag("second").assert(current)
            assertMarkerColor("first", colors.surface.toArgb())
            assertMarkerColor("second", colors.primary.toArgb())
        }
    }

    private fun assertMarkerColor(tag: String, expected: Int) {
        val row = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        val markerCenter = (row.width * 5.5f / 176f).roundToInt()
        assertEquals(expected, row[markerCenter, row.height / 2].toArgb())
    }
}
