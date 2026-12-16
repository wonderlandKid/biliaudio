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
import androidx.compose.ui.graphics.Color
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
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LyricLineHighlightTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun currentStateMovesToTheWordSyncedLineWithoutRowDecoration() {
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
            assertNoRowDecoration("first", colors.surface.toArgb())
            assertNoRowDecoration("second", colors.surface.toArgb())

            compose.runOnIdle { activeLine.intValue = 1 }
            compose.onNodeWithTag("first").assert(inactive)
            compose.onNodeWithTag("second").assert(current)
            assertNoRowDecoration("first", colors.surface.toArgb())
            assertNoRowDecoration("second", colors.surface.toArgb())
        }
    }

    @Test
    fun sungSweepFillsOnlyTheWordInProgressWithoutMovingWrappedLines() {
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

    @Test
    fun wordTailReachesFullForegroundWithoutJumpAndSharesBandAcrossContinuousWords() {
        val frameTime = mutableStateOf(0L)
        val line = LyricItem.WordsLyric(
            words = listOf(
                LyricItem.WordsLyric.WordWithTiming("MMMM", 0L, 1_000L),
                LyricItem.WordsLyric.WordWithTiming("WWWW", 1_000L, 2_000L),
            ),
            translation = emptyList(),
            startTime = 0L,
            endTime = 2_000L,
            key = "continuous",
            content = "MMMM WWWW",
        )

        compose.setContent {
            val colors = lightColorScheme(surface = Color.White, onSurface = Color.Black)
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                    Column(Modifier.width(320.dp).background(colors.surface)) {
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
        compose.runOnIdle { frameTime.value = 0L }
        val start = row.captureToImage().toPixelMap()
        compose.runOnIdle { frameTime.value = 999L }
        val beforeBoundary = row.captureToImage().toPixelMap()
        compose.runOnIdle { frameTime.value = 1_000L }
        val atBoundary = row.captureToImage().toPixelMap()
        compose.runOnIdle { frameTime.value = 2_000L }
        val complete = row.captureToImage().toPixelMap()

        val background = Color.White.toArgb()
        val occupied = occupiedColumns(complete, background)
        var firstWordStart = -1
        var lastWordEnd = -1
        for (x in occupied.indices) {
            if (occupied[x]) {
                if (firstWordStart < 0) firstWordStart = x
                lastWordEnd = x
            }
        }
        assertTrue(firstWordStart >= 0 && lastWordEnd > firstWordStart)
        var gapStart = -1
        var gapLength = 0
        var x = firstWordStart
        while (x <= lastWordEnd) {
            if (!occupied[x]) {
                val startX = x
                while (x <= lastWordEnd && !occupied[x]) x++
                if (x - startX > gapLength) {
                    gapStart = startX
                    gapLength = x - startX
                }
            } else {
                x++
            }
        }
        assertTrue("expected a space between the two words", gapStart >= 0 && gapLength > 0)
        val boundaryX = gapStart + gapLength / 2
        val secondWordStart = gapStart + gapLength

        // 词尾跨过边界时没有从半透明突然跳到实心。
        assertTrue(
            "word boundary should stay continuous, maxDelta=${maxChannelDelta(beforeBoundary, atBoundary)}",
            maxChannelDelta(beforeBoundary, atBoundary) <= 10,
        )
        // 已唱部分到达边界时已是 100% 前景色，而不是半透明叠层。
        val firstWordLeftEnd = firstWordStart + (boundaryX - firstWordStart) * 2 / 5
        assertEquals(
            minBrightness(complete, firstWordStart, firstWordLeftEnd),
            minBrightness(atBoundary, firstWordStart, firstWordLeftEnd),
        )
        // 连续相邻的后一个词在自身进度仍为 0 时已被跨词渐变带点亮。
        assertTrue(
            changedPixelsInColumns(
                before = start,
                after = atBoundary,
                startX = secondWordStart,
                endX = minOf(complete.width - 1, secondWordStart + 16),
            ) > 0,
        )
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

    private fun changedPixelsInColumns(
        before: PixelMap,
        after: PixelMap,
        startX: Int,
        endX: Int,
    ): Int {
        var changed = 0
        for (y in 0 until before.height) {
            for (x in startX..endX) {
                if (before[x, y] != after[x, y]) changed++
            }
        }
        return changed
    }

    private fun maxChannelDelta(before: PixelMap, after: PixelMap): Int {
        var maxDelta = 0
        for (y in 0 until before.height) {
            for (x in 0 until before.width) {
                val first = before[x, y].toArgb()
                val second = after[x, y].toArgb()
                val redDelta = abs(((first shr 16) and 0xFF) - ((second shr 16) and 0xFF))
                val greenDelta = abs(((first shr 8) and 0xFF) - ((second shr 8) and 0xFF))
                val blueDelta = abs((first and 0xFF) - (second and 0xFF))
                maxDelta = maxOf(maxDelta, redDelta, greenDelta, blueDelta)
            }
        }
        return maxDelta
    }

    private fun occupiedColumns(map: PixelMap, background: Int): BooleanArray {
        val occupied = BooleanArray(map.width)
        for (x in 0 until map.width) {
            for (y in 0 until map.height) {
                if (map[x, y].toArgb() != background) {
                    occupied[x] = true
                    break
                }
            }
        }
        return occupied
    }

    private fun minBrightness(map: PixelMap, startX: Int, endX: Int): Int {
        var minValue = Int.MAX_VALUE
        for (y in 0 until map.height) {
            for (x in startX..endX) {
                val argb = map[x, y].toArgb()
                val brightness = ((argb shr 16) and 0xFF) + ((argb shr 8) and 0xFF) + (argb and 0xFF)
                if (brightness < minValue) minValue = brightness
            }
        }
        return minValue
    }

    private fun assertNoRowDecoration(tag: String, background: Int) {
        val row = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
        val markerCenter = (row.width * 5.5f / 176f).roundToInt()
        val middle = row.height / 2
        assertEquals(background, row[markerCenter, middle].toArgb())
        assertEquals(background, row[row.width - markerCenter - 1, middle].toArgb())
    }
}
