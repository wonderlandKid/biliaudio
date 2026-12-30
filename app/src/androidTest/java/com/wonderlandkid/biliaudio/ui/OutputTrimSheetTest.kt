package com.wonderlandkid.biliaudio.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wonderlandkid.biliaudio.ui.settings.OutputTrimSheet
import com.wonderlandkid.biliaudio.ui.theme.BiliAudioTheme
import org.junit.Rule
import org.junit.Test

class OutputTrimSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun stepAndResetOnlyCurrentOutput() {
        compose.setContent { BiliAudioTheme { OutputTrimSheet {} } }
        val reset = compose.onNodeWithText("重置")
        reset.performClick()
        compose.onNodeWithContentDescription("提高 0.5 dB").assertIsNotEnabled()
        repeat(3) { compose.onNodeWithContentDescription("降低 0.5 dB").performClick() }
        compose.onNodeWithText("-1.5 dB").assertIsDisplayed()
        compose.onNodeWithContentDescription("提高 0.5 dB").performClick()
        compose.onNodeWithText("-1.0 dB").assertIsDisplayed()
        reset.performClick()
        compose.onNodeWithText("0.0 dB").assertIsDisplayed()
    }
}
