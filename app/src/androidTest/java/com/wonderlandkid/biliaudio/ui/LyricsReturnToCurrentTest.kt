package com.wonderlandkid.biliaudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.ui.player.lyrics.LYRIC_LIST_TEST_TAG
import com.wonderlandkid.biliaudio.ui.player.lyrics.LYRIC_RETURN_BUTTON_TEST_TAG
import com.wonderlandkid.biliaudio.ui.player.lyrics.LyricReturnButtonState
import com.wonderlandkid.biliaudio.ui.player.lyrics.LyricsActionSurface
import com.wonderlandkid.biliaudio.ui.player.lyrics.LyricsBottomControls
import com.wonderlandkid.biliaudio.ui.player.lyrics.SyncedLyricsList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LyricsReturnToCurrentTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun returnToCurrentButtonScrollsBackWithoutSeekingAndResumesFollow() {
        val now = mutableLongStateOf(10_000L)
        val seeked = mutableStateOf<Long?>(null)
        val timeline = testTimeline()
        compose.setContent {
            LyricsTestHarness(
                timeline = timeline,
                frameTime = now,
                onSeekToLine = { seeked.value = it },
            )
        }

        compose.waitUntil(timeoutMillis = 5_000) { hasLine(10) }
        assertFalse(returnButtonExists())

        scrollCurrentLineOutOfViewport()
        assertFalse(hasLine(10))
        assertTrue(returnButtonExists())

        compose.onNodeWithTag(LYRIC_RETURN_BUTTON_TEST_TAG).performClick()
        compose.waitUntil(timeoutMillis = 5_000) { hasLine(10) }
        compose.waitUntil(timeoutMillis = 5_000) { !returnButtonExists() }
        compose.waitForIdle()
        compose.runOnIdle { assertNull(seeked.value) }

        // 回到当前句后已恢复跟随：远距离切到另一句会自动滚过去。
        compose.runOnIdle { now.longValue = 0L }
        compose.waitUntil(timeoutMillis = 5_000) { hasLine(0) }
        compose.runOnIdle { assertNull(seeked.value) }
    }

    @Test
    fun returnButtonHidesWhenCurrentLineEntersViewport() {
        val now = mutableLongStateOf(10_000L)
        val timeline = testTimeline()
        compose.setContent {
            LyricsTestHarness(
                timeline = timeline,
                frameTime = now,
                onSeekToLine = {},
            )
        }

        compose.waitUntil(timeoutMillis = 5_000) { hasLine(10) }
        scrollCurrentLineOutOfViewport()
        assertFalse(hasLine(10))
        assertTrue(returnButtonExists())

        compose.onNodeWithTag(LYRIC_LIST_TEST_TAG).performScrollToIndex(10)
        compose.waitForIdle()
        assertTrue(hasLine(10))
        compose.waitUntil(timeoutMillis = 5_000) { !returnButtonExists() }
    }

    @Test
    fun tappingAnotherLineSeeksAndImmediatelyResumesFollow() {
        val now = mutableLongStateOf(10_000L)
        val seeked = mutableStateOf<Long?>(null)
        val timeline = testTimeline()
        compose.setContent {
            LyricsTestHarness(
                timeline = timeline,
                frameTime = now,
                onSeekToLine = { seeked.value = it },
            )
        }

        compose.waitUntil(timeoutMillis = 5_000) { hasLine(10) }
        scrollCurrentLineOutOfViewport()
        assertTrue(returnButtonExists())

        val target = (0 until 24).firstOrNull { it != 10 && hasLine(it) }
        assertNotNull(target)
        val targetIndex = target!!
        compose.onNodeWithText("Line $targetIndex").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(targetIndex * 1_000L, seeked.value ?: Long.MIN_VALUE) }
        compose.waitUntil(timeoutMillis = 5_000) { !returnButtonExists() }

        compose.runOnIdle { now.longValue = targetIndex * 1_000L }
        compose.waitForIdle()
        compose.runOnIdle { now.longValue = 0L }
        compose.waitUntil(timeoutMillis = 5_000) { hasLine(0) }
    }

    @Test
    fun bottomControlsAvoidOverlapOnNarrowScreens() {
        val width = mutableStateOf(200.dp)
        compose.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .width(width.value)
                        .height(200.dp),
                ) {
                    LyricsBottomControls(
                        returnState = LyricReturnButtonState.CurrentBelow,
                        onReturnClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Box(Modifier.width(80.dp).height(40.dp).testTag("action_one"))
                        Box(Modifier.width(80.dp).height(40.dp).testTag("action_two"))
                    }
                }
            }
        }

        val narrowReturn = compose.onNodeWithTag(LYRIC_RETURN_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()
        val actionOne = compose.onNodeWithTag("action_one").getUnclippedBoundsInRoot()
        val actionTwo = compose.onNodeWithTag("action_two").getUnclippedBoundsInRoot()
        assertFalse(narrowReturn.overlaps(actionOne))
        assertFalse(narrowReturn.overlaps(actionTwo))
        assertTrue(narrowReturn.bottom <= actionOne.top)

        compose.runOnIdle { width.value = 480.dp }
        compose.waitForIdle()
        val wideReturn = compose.onNodeWithTag(LYRIC_RETURN_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()
        val wideActionOne = compose.onNodeWithTag("action_one").getUnclippedBoundsInRoot()
        val wideActionTwo = compose.onNodeWithTag("action_two").getUnclippedBoundsInRoot()
        assertFalse(wideReturn.overlaps(wideActionOne))
        assertFalse(wideReturn.overlaps(wideActionTwo))
        assertTrue(wideReturn.right <= wideActionOne.left)
    }

    @Test
    fun bottomActionsShareMinimumTouchHeight() {
        compose.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .width(480.dp)
                        .height(200.dp),
                ) {
                    LyricsBottomControls(
                        returnState = LyricReturnButtonState.CurrentBelow,
                        onReturnClick = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        LyricsActionSurface(
                            onClick = {},
                            contentDescription = "歌词来源",
                            modifier = Modifier.testTag("lyric_source_action"),
                        ) {
                            Text("歌词来源")
                        }
                        LyricsActionSurface(
                            onClick = {},
                            contentDescription = "歌词时间偏移",
                            modifier = Modifier.testTag("lyric_offset_action"),
                        ) {
                            Text("+0.3s")
                        }
                    }
                }
            }
        }

        val returnBounds = compose.onNodeWithTag(LYRIC_RETURN_BUTTON_TEST_TAG).getUnclippedBoundsInRoot()
        val sourceBounds = compose.onNodeWithTag("lyric_source_action").getUnclippedBoundsInRoot()
        val offsetBounds = compose.onNodeWithTag("lyric_offset_action").getUnclippedBoundsInRoot()
        listOf(returnBounds, sourceBounds, offsetBounds).forEach { bounds ->
            assertTrue("操作触控高度至少 48dp", bounds.touchHeightDp >= 48f)
            assertTrue("操作触控宽度至少 48dp", bounds.touchWidthDp >= 48f)
        }
        assertEquals(returnBounds.touchHeightDp, sourceBounds.touchHeightDp, 0.5f)
        assertEquals(sourceBounds.touchHeightDp, offsetBounds.touchHeightDp, 0.5f)
    }

    private fun testTimeline(): LyricsTimeline =
        LyricsTimeline.of(
            (0 until 24).map { index ->
                LyricItem.NormalLyric(
                    content = "Line $index",
                    time = index * 1_000L,
                    key = "line-$index",
                )
            },
        )

    private fun hasLine(index: Int): Boolean =
        compose.onAllNodesWithText("Line $index").fetchSemanticsNodes().isNotEmpty()

    private fun returnButtonExists(): Boolean =
        compose.onAllNodesWithTag(LYRIC_RETURN_BUTTON_TEST_TAG).fetchSemanticsNodes().isNotEmpty()

    private fun scrollCurrentLineOutOfViewport() {
        var attempts = 0
        while ((hasLine(10) || !returnButtonExists()) && attempts < 4) {
            compose.onNodeWithTag(LYRIC_LIST_TEST_TAG).performTouchInput { swipeUp() }
            compose.waitForIdle()
            attempts++
        }
    }

    private fun DpRect.overlaps(other: DpRect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    private val DpRect.touchWidthDp: Float get() = right.value - left.value
    private val DpRect.touchHeightDp: Float get() = bottom.value - top.value
}

@Composable
private fun LyricsTestHarness(
    timeline: LyricsTimeline,
    frameTime: State<Long>,
    onSeekToLine: (Long) -> Unit,
) {
    var returnState by remember { mutableStateOf(LyricReturnButtonState.Hidden) }
    var returnRequest by remember { mutableIntStateOf(0) }
    val playingIndex = remember(timeline) {
        derivedStateOf { timeline.indexAt(frameTime.value) }
    }
    MaterialTheme {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
            Box(
                modifier = Modifier
                    .width(320.dp)
                    .height(420.dp),
            ) {
                SyncedLyricsList(
                    timeline = timeline,
                    frameTime = frameTime,
                    playingIndexState = playingIndex,
                    onSeekToLine = onSeekToLine,
                    returnRequest = returnRequest,
                    onReturnStateChange = { returnState = it },
                    autoScrollPauseMs = 60_000L,
                    modifier = Modifier.fillMaxSize(),
                )
                LyricsBottomControls(
                    returnState = returnState,
                    onReturnClick = { returnRequest++ },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Box(Modifier.width(140.dp).height(40.dp))
                }
            }
        }
    }
}
