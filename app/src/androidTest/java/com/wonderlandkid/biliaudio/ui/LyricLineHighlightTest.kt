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
import androidx.compose.ui.graphics.PixelMap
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
import org.junit.Assert.assertTrue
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
            assertRowDecoration("first", colors.primary.toArgb(), colors.surface.toArgb())
            assertRowDecoration("second", colors.surface.toArgb(), colors.surface.toArgb())

            compose.runOnIdle { activeLine.intValue = 1 }
            compose.onNodeWithTag("first").assert(inactive)
            compose.onNodeWithTag("second").assert(current)
            assertRowDecoration("first", colors.surface.toArgb(), colors.surface.toArgb())
            assertRowDecoration("second", colors.primary.toArgb(), colors.surface.toArgb())
        }
    }

    @Test
    fun sungStrokeFillsOnlyTheWordInProgressWithoutMovingWrappedLines() {
        val frameTime = mutableStateOf(0L)
        val dark = mutableStateOf(false)
        val line = LyricItem.WordsLyric(
            words = listOf(
                LyricItem.WordsLyric.WordWithTiming("MMMM", 0L, 1_000L),
                LyricItem.WordsLyric.WordWithTiming("Wider", 2_000L, 3_000L),
            ),
            translation = listOf(LyricItem.WordsLyric.Translation("译文位置保持稳定", "zh")),
            startTime = 0L,
            endTime = 3_000L,
            key = "wrapped",
            content = "MMMM Wider lyrics wrap onto several rows",
        )

        compose.setContent {
            val colors = if (dark.value) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                    Column(Modifier.width(176.dp).background(colors.surface)) {
                        LyricLineRow(
                            line = line,
                            currentTimeState = frameTime,
                            isActive = true,
                            onClick = {},
                            modifier = Modifier.testTag(line.key),
                        )
                    }
                }
            }
        }

        val row = compose.onNodeWithTag(line.key)
        for (isDark in listOf(false, true)) {
            compose.runOnIdle {
                dark.value = isDark
                frameTime.value = 0L
            }
            val before = row.captureToImage().toPixelMap()

            compose.runOnIdle { frameTime.value = 500L }
            val halfway = row.captureToImage().toPixelMap()
            val changedHalfway = changedPixels(before, halfway)
            assertTrue(changedHalfway > 0)

            compose.runOnIdle { frameTime.value = 1_000L }
            val after = row.captureToImage().toPixelMap()
            assertTrue(changedPixels(before, after) > changedHalfway)
            assertEquals(0, changedPixels(before, after, startY = before.height / 2))
        }
    }

    private fun changedPixels(before: PixelMap, after: PixelMap, startY: Int = 0): Int {
        assertEquals(before.width, after.width)
        assertEquals(before.height, after.height)
        var changed = 0
        for (y in startY until before.height) {
            for (x in 0 until before.width) {
                if (before[x, y] != after[x, y]) changed++
            }
        }
        return changed
    }

    private fun assertRowDecoration(tag: String, marker: Int, background: Int) {
        val row = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        val markerCenter = (row.width * 5.5f / 176f).roundToInt()
        val middle = row.height / 2
        assertEquals(marker, row[markerCenter, middle].toArgb())
        assertEquals(background, row[row.width - markerCenter - 1, middle].toArgb())
    }
}
