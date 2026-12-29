package com.wonderlandkid.biliaudio.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.AudioLabel
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.player.QueueSummary
import com.wonderlandkid.biliaudio.ui.player.NowPlayingScreen
import com.wonderlandkid.biliaudio.ui.player.PlayerPage
import com.wonderlandkid.biliaudio.ui.player.PlayerViewport
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlayerPagerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun queueSelectionAndCollapseKeepTheBrowsedPosition() {
        val queue = List(40) { i ->
            val track = Track(
                id = i + 1L, uid = "test-$i", albumId = 1, index = i,
                title = if (i == 21) "A very long song title that wraps onto two lines" else "Song $i",
                startMs = 0, endMs = 60000,
            )
            QueueEntry(track, 1, "Album", "Artist", "", albumDurationMs = 60000)
        }
        fun playback(i: Int) = PlaybackState(queueKey = "album:1", queue = queue, currentIndex = i)
        val playbackState = MutableStateFlow(playback(0))
        val horizontal = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
        val pager = compose.onNode(horizontal and !hasAnyAncestor(horizontal))
        val list = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val progress = mutableFloatStateOf(1f)
        var page = PlayerPage.Cover
        compose.setContent {
            val controller = rememberAppContainer().playbackController
            val model = remember {
                object : PlaybackController by controller {
                    override val state = playbackState
                    override val sessions = MutableStateFlow(
                        listOf(QueueSummary("album:1", "Album", queue.first(), 0, active = true, completed = false))
                    )
                    override fun jumpToQueueIndex(index: Int) { playbackState.value = playback(index) }
                }
            }
            // 模拟外层的收起回调，分页拦截返回时该回调不会触发。
            BackHandler(enabled = progress.floatValue > 0f) { progress.floatValue = 0f }
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    NowPlayingScreen(
                        progress = progress.floatValue, initialPage = PlayerPage.Cover,
                        onPageChanged = { page = it },
                        viewport = PlayerViewport(
                            compactContentSize = DpSize(maxWidth, 64.dp),
                            expandedContentSize = DpSize(maxWidth, maxHeight),
                            statusBarInset = 0.dp, bottomInset = 0.dp, coverRequestPx = 128,
                            headingDrag = Modifier, onOpenArtist = { error("意外跳到艺术家") },
                            onOpenAlbum = { error("意外跳到专辑") },
                        ),
                        modifier = Modifier.fillMaxSize(), controller = model,
                    )
                }
            }
        }
        compose.runOnIdle { playbackState.value = playbackState.value.copy(positionMs = 17000, audioLabel = AudioLabel("FLAC", 1200)) }
        compose.onNodeWithText("FLAC · 1200 kbps").assertIsDisplayed()
        compose.onNodeWithText("00:17").assertIsDisplayed()
        compose.onNodeWithContentDescription("当前队列").performClick()
        compose.onNodeWithText("当前队列").assertDoesNotExist()
        list.performScrollToIndex(20)
        val bounds = list.fetchSemanticsNode().boundsInRoot
        val firstRow = compose.onNodeWithText("Song 20")
        val rowTop = firstRow.fetchSemanticsNode().boundsInRoot.top
        for (i in listOf(21, 22)) {
            compose.onNodeWithText(queue[i].track.title).performClick()
            assertEquals(bounds, list.fetchSemanticsNode().boundsInRoot)
            assertEquals(rowTop, firstRow.fetchSemanticsNode().boundsInRoot.top)
            compose.runOnIdle {
                assertEquals(i, playbackState.value.currentIndex)
                assertEquals(PlayerPage.Queue, page)
            }
        }
        fun collapseAndRestore(expected: PlayerPage) {
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle {
                assertEquals(0f, progress.floatValue, 0f)
                assertEquals(expected, page)
                progress.floatValue = 1f
            }
            compose.runOnIdle { assertEquals(expected, page) }
        }

        collapseAndRestore(PlayerPage.Queue)
        firstRow.assertIsDisplayed()
        list.performTouchInput { swipeLeft() }
        collapseAndRestore(PlayerPage.Cover)
        pager.performTouchInput { swipeRight() }
        firstRow.assertIsDisplayed()
        pager.performTouchInput { swipeLeft() }
        pager.performTouchInput { swipeLeft() }
        collapseAndRestore(PlayerPage.Lyrics)
    }
}
