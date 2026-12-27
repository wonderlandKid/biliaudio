package com.wonderlandkid.biliaudio.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.player.PlaylistPanel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import com.wonderlandkid.biliaudio.ui.player.EditableTracks
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.settings.LoudnessPage
import com.wonderlandkid.biliaudio.ui.settings.LoudnessScreen
import com.wonderlandkid.biliaudio.ui.imports.ReplaceLibraryDialog
import com.wonderlandkid.biliaudio.ui.components.BiliContentTabs
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.library.AlphabetIndexBar
import com.wonderlandkid.biliaudio.ui.playlist.PlaylistDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SharedComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun testQueue() = (0..2).map { i ->
        val track = Track(uid = "uid$i", albumId = 1, index = i, title = "歌曲$i", startMs = 0, endMs = 1000)
        QueueEntry(track, 1, "测试专辑", "歌手", "", albumDurationMs = 3000, groupId = if (i < 2) "group" else null)
    }

    @Test
    fun editorExposesOnlyAlbumAndStandaloneHandles() {
        val queue = testQueue()
        var result = queue
        compose.setContent { MaterialTheme { EditableTracks(queue, { result = it }) } }
        compose.onNodeWithText("歌曲1").assertDoesNotExist()
        compose.onNodeWithText("测试专辑").performClick()
        compose.onNodeWithText("歌曲1").assertIsDisplayed()
        val handles = compose.onAllNodesWithContentDescription("长按拖动排序", useUnmergedTree = true)
        handles.assertCountEquals(2)
        compose.onAllNodesWithContentDescription("移除散曲").assertCountEquals(1)
        compose.onNodeWithText("测试专辑").performClick()
        val distance = handles[1].fetchSemanticsNode().boundsInRoot.top - handles[0].fetchSemanticsNode().boundsInRoot.top
        handles[0].performTouchInput {
            down(center)
            advanceEventTime(800)
            moveTo(center + androidx.compose.ui.geometry.Offset(0f, distance))
            up()
        }
        compose.runOnIdle { assertEquals(listOf("uid2", "uid0", "uid1"), result.map { it.track.uid }) }
    }

    @Test
    fun collapsingAlbumKeepsOriginalPlaybackIndices() {
        val queue = testQueue()
        var picked = -1
        compose.setContent {
            MaterialTheme { PlaylistPanel(rememberLazyListState(), queue, 0, false, { picked = it }) }
        }
        compose.onNodeWithText("歌曲1").assertIsDisplayed()
        compose.onNodeWithText("测试专辑").performClick()
        compose.onNodeWithText("歌曲1").assertDoesNotExist()
        compose.onNodeWithText("歌曲2").performClick()
        compose.runOnIdle { assertEquals(2, picked) }
        compose.onNodeWithText("测试专辑").performClick()
        compose.onNodeWithText("歌曲1").performClick()
        compose.runOnIdle { assertEquals(1, picked) }
    }

    @Test
    fun overwriteRequiresExplicitConfirmationAndShowsWarning() {
        var confirmed = false
        compose.setContent {
            MaterialTheme { ReplaceLibraryDialog({ confirmed = true }, {}) }
        }
        compose.onNodeWithText("覆盖会移除", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(false, confirmed) }
        compose.onNodeWithText("覆盖全库").performClick()
        compose.runOnIdle { assertEquals(true, confirmed) }
    }

    @Test
    fun advancedLoudnessRetainsAllParameterRanges() {
        compose.setContent {
            MaterialTheme { LoudnessScreen(LoudnessPage.Advanced, {}, {}, {}) }
        }
        fun verify(title: String, range: IntRange, unit: String) {
            compose.onNodeWithText(title).performScrollTo().performClick()
            for (n in range) {
                compose.onAllNodesWithText("$n $unit")[0].assertExists()
            }
            compose.onNodeWithText("取消").performClick()
        }
        verify("目标响度", -23..-12, "LUFS")
        verify("最大自动提升", 0..12, "dB")
        verify("峰值上限", -3..-1, "dBTP")
    }

    @Test
    fun missingPlaylistShowsAReturnAction() {
        var returns = 0
        compose.setContent {
            MaterialTheme {
                PlaylistDetailScreen(playlistId = Long.MAX_VALUE, onBack = { returns++ })
            }
        }

        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("找不到歌单").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("返回").performClick()
        compose.runOnIdle { assertEquals(1, returns) }
    }

    @Test
    fun coveredCurrentTrackReportsPausedStateAndCanPlay() {
        var clicks = 0
        compose.setContent {
            MaterialTheme {
                TrackRow(
                    title = "当前曲名",
                    subtitle = null,
                    durationMs = null,
                    onClick = { clicks++ },
                    isCurrent = true,
                    isPlaying = false,
                    leading = { Box(Modifier.size(48.dp)) },
                )
            }
        }

        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前曲目，已暂停"))
            .performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun destructiveConfirmationDisablesActionsWhileRunning() {
        compose.setContent {
            var busy by remember { mutableStateOf(false) }
            MaterialTheme {
                BiliDestructiveConfirmation(
                    title = "删除歌单？",
                    description = "音乐库里的歌曲会保留。",
                    confirmLabel = "删除",
                    busyLabel = "正在删除…",
                    busy = busy,
                    onConfirm = { busy = true },
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("删除").assertIsEnabled().performClick()
        compose.onNodeWithText("正在删除…").assertIsNotEnabled()
        compose.onNodeWithText("取消").assertIsNotEnabled()
    }

    @Test
    fun contentTabsExposeTheSelectedTab() {
        compose.setContent {
            var index by remember { mutableStateOf(0) }
            MaterialTheme {
                BiliContentTabs(labels = listOf("歌曲", "专辑"), selectedIndex = index, onSelect = { index = it })
            }
        }

        compose.onNodeWithText("歌曲").assertIsSelected()
        compose.onNodeWithText("专辑").performClick().assertIsSelected()
    }

    @Test
    fun alphabetIndexExposesTheSameSelectionThroughSemantics() {
        compose.setContent {
            var selected by remember { mutableStateOf("A") }
            MaterialTheme {
                Box(Modifier.size(160.dp)) {
                    AlphabetIndexBar(
                        labels = listOf("A", "B"),
                        activeLabelProvider = { selected },
                        onSelect = { selected = it },
                        modifier = Modifier.size(120.dp),
                    )
                }
            }
        }

        compose.onNodeWithText("A").assertIsSelected()
        compose.onNodeWithText("B").performClick().assertIsSelected()
    }
}
