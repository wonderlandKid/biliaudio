package com.wonderlandkid.biliaudio.player.desktop

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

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
            view.setWindowWidth(80)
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

    @Test
    fun maskModes_andWidthLimit_keepMainLineStable() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val appearance = DesktopLyricsAppearance()
            val view = DesktopLyricsWindowView(ApplicationProvider.getApplicationContext(), appearance)
            val limit = (240 * view.resources.displayMetrics.density).toInt()
            view.setWindowWidth(limit)
            render(view, main = "Hi")
            val singleWidth = view.preferredWindowWidthPx()
            val main = view.getChildAt(0)
            val mainTop = main.top
            val mainHeight = main.height
            assertEquals(view.heightWithMainOnly, view.height)
            assertFalse(view.updateScroll(3_000L))

            val longTranslation = "这是一句很长的翻译。".repeat(12)
            render(view, main = "Hi", translation = longTranslation)
            assertEquals(limit, view.width)
            assertEquals(view.preferredHeight, view.height)
            assertEquals(mainTop, main.top)
            assertEquals(mainHeight, main.height)
            assertTrue(view.updateScroll(3_000L))
            assertEquals(0x66, maskAlpha(view, view.width / 2, view.height - view.paddingBottom / 2))

            view.updateAppearance(appearance.copy(backgroundCoversTranslation = false))
            render(view, main = "Hi", translation = longTranslation)
            assertEquals(view.heightWithMainOnly, view.getChildAt(1).top)
            assertEquals(mainTop, main.top)
            assertEquals(0, maskAlpha(view, view.width / 2, view.height - view.paddingBottom / 2))
            assertEquals(0, maskAlpha(view, view.paddingLeft, view.paddingTop))
            assertEquals(0x66, maskAlpha(view, view.width / 2, view.paddingTop / 2))

            view.updateAppearance(appearance.copy(fixedBackgroundWidth = true, backgroundCoversTranslation = false))
            render(view, main = "Hi")
            assertEquals(limit, view.width)
            assertEquals(mainTop, main.top)
            assertEquals(0x66, maskAlpha(view, view.paddingLeft, view.paddingTop / 2))

            view.updateAppearance(appearance.copy(backgroundEnabled = false, fixedBackgroundWidth = true))
            render(view, main = "Hi")
            assertEquals(singleWidth, view.width)
            assertEquals(0, maskAlpha(view, view.width / 2, view.paddingTop / 2))

            render(view, main = "Long original lyrics ".repeat(24))
            assertEquals(limit, view.width)
            assertEquals(mainHeight, main.height)
            assertTrue(view.updateScroll(4_000L))
            assertTrue(view.mainScrollFractionForTest() > 0f)
            assertFalse(view.updateScroll(5_000L))
            assertEquals(1f, view.mainScrollFractionForTest(), 0f)
        }
    }

    private fun render(view: DesktopLyricsWindowView, main: String, translation: String? = null) {
        view.render(
            DesktopLyricsContent(main, translation),
            LyricItem.NormalLyric(content = main, time = 1_000L, key = "width"),
            endMs = 5_000L,
            timeMs = 1_000L,
        )
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.preferredWindowWidthPx(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.UNSPECIFIED,
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun maskAlpha(view: DesktopLyricsWindowView, x: Int, y: Int): Int {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        return try {
            view.draw(Canvas(bitmap))
            Color.alpha(bitmap.getPixel(x, y))
        } finally {
            bitmap.recycle()
        }
    }
}
