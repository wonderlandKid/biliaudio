package com.wonderlandkid.biliaudio.ui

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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.ui.settings.LoudnessPage
import com.wonderlandkid.biliaudio.ui.settings.LoudnessScreen
import com.wonderlandkid.biliaudio.ui.settings.TreeImportModeDialog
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

    @Test
    fun backupModeChangesRequireExplicitConfirmationAndExposeOverwriteWarning() {
        var confirmed: ArchiveImportMode? = null
        compose.setContent {
            var mode by remember { mutableStateOf(ArchiveImportMode.MERGE) }
            MaterialTheme {
                TreeImportModeDialog(mode, { mode = it }, { confirmed = mode }, {})
            }
        }
        compose.onNodeWithText("覆盖全库").performScrollTo().performClick()
        compose.onNodeWithText("覆盖会移除", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, confirmed) }
        compose.onNodeWithText("仅更新分割点").performScrollTo().performClick()
        compose.onNodeWithText("覆盖会移除", substring = true).assertDoesNotExist()
        compose.onNodeWithText("开始恢复").performClick()
        compose.runOnIdle { assertEquals(ArchiveImportMode.SEGMENTS_ONLY, confirmed) }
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
