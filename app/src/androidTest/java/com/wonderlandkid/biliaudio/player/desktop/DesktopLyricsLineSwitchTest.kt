package com.wonderlandkid.biliaudio.player.desktop

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 桌面歌词切行首帧：新行必须用自己的滚动时间轴，不能沿用上一行的 fraction。
 */
@RunWith(AndroidJUnit4::class)
class DesktopLyricsLineSwitchTest {

    @Test
    fun newLineFirstFrameUsesOwnScrollProgress() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var view: DesktopLyricsWindowView
        var afterSwitch = 0f
        var midLine = 0f
        instrumentation.runOnMainSync {
            view = DesktopLyricsWindowView(
                ApplicationProvider.getApplicationContext(),
                DesktopLyricsAppearance(),
            )
            view.setLineWidthLimit(80)
            val repeatedText = "A".repeat(80)
            val lineA = LyricItem.NormalLyric(
                content = repeatedText,
                time = 1_000L,
                key = "a",
            )
            view.render(
                DesktopLyricsContent(main = repeatedText, translation = null),
                lineA,
                endMs = 5_000L,
                timeMs = 4_800L,
            )
            assertTrue(view.mainScrollFractionForTest() > 0.5f)
            val redrawsBeforeSwitch = view.mainRedrawCountForTest()

            // 同文、异时的下一句：文字布局尺寸不变，仍必须按新行时间轴重绘。
            val lineB = LyricItem.NormalLyric(
                content = repeatedText,
                time = 5_000L,
                key = "b",
            )
            view.render(
                DesktopLyricsContent(main = repeatedText, translation = null),
                lineB,
                endMs = 9_000L,
                timeMs = 6_000L,
            )
            afterSwitch = view.mainScrollFractionForTest()
            assertTrue(view.mainRedrawCountForTest() > redrawsBeforeSwitch)

            val lineC = LyricItem.NormalLyric(
                content = "C".repeat(80),
                time = 9_000L,
                key = "c",
            )
            view.render(
                DesktopLyricsContent(main = "C".repeat(80), translation = null),
                lineC,
                endMs = 13_000L,
                timeMs = 11_000L,
            )
            midLine = view.mainScrollFractionForTest()
        }
        assertTrue("same-text switch fraction=$afterSwitch", afterSwitch > 0.05f && afterSwitch < 0.3f)
        assertTrue("mid-line fraction=$midLine", midLine > 0.2f && midLine < 0.8f)
    }
}
