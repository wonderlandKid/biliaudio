package com.wonderlandkid.biliaudio.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.player.lyrics.LyricsUiState
import com.wonderlandkid.biliaudio.ui.player.lyrics.LyricsSourceSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LyricsSourceSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectedVersionStaysVisibleAndOtherVersionsRemainSelectable() {
        val song = OnlineLyricCandidate(1, "认识你", "方大同", "Soulboy", durationSec = 331, rawLyrics = "test")
        val live = song.copy(id = 2, name = "认识你 (Live)", album = "演唱会")
        var picked: Long? = null
        compose.setContent {
            MaterialTheme {
                LyricsSourceSheet(
                    state = LyricsUiState(
                        sourceType = LyricSourceType.ONLINE, rawText = song.rawLyrics, sourceName = song.name,
                        selectedCandidateId = song.id, candidates = listOf(song, live),
                        candidateFormats = mapOf(song.id to "双语 · 同步"),
                    ),
                    onSelectCandidate = { picked = it.id }, onSearchOnline = {}, onImportLocal = {},
                    onUseLocal = {}, onUseOnline = {}, onSuppress = {}, onRestoreAuto = {}, onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("方大同 · Soulboy").assertIsDisplayed()
        compose.onNodeWithText("05:31 · 网易云音乐 · 双语 · 同步").assertIsDisplayed()
        compose.onNodeWithText(live.name).assertDoesNotExist()
        compose.onNodeWithText("展开其他版本（1）").performClick()
        compose.onNodeWithContentDescription("当前使用的歌词").assertIsDisplayed()
        compose.onNodeWithText(live.name).performClick()
        compose.runOnIdle { assertEquals(live.id, picked) }
    }
}
