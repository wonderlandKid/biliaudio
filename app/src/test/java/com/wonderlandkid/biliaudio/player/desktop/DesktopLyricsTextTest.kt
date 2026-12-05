package com.wonderlandkid.biliaudio.player.desktop

import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopLyricsTextTest {

    @Test
    fun bilingualNormalLine_hasMainAndTranslation() {
        val parsed = LyricsParser.parse(
            """
            [00:00.00]I loved you most
            [00:00.00]我最爱你
            """.trimIndent(),
        )
        val content = desktopLyricsContent(parsed.lines.single())

        assertEquals(DesktopLyricsContent("I loved you most", "我最爱你"), content)
    }

    @Test
    fun lineWithoutTranslation_keepsSingleLine() {
        val parsed = LyricsParser.parse("[00:00.00]Instrumental\n[00:05.00]No translation here")
        val content = desktopLyricsContent(parsed.lines.first())

        assertEquals(DesktopLyricsContent("Instrumental", null), content)
    }

    @Test
    fun onlyLinesWithTranslation_showSecondLine() {
        val parsed = LyricsParser.parse(
            """
            [00:00.00]First line
            [00:00.00]第一行
            [00:05.00]No translation
            [00:10.00]Third line
            [00:10.00]第三行
            """.trimIndent(),
        )
        val timeline = LyricsTimeline.of(parsed.lines)

        assertEquals(DesktopLyricsContent("First line", "第一行"), desktopLyricsContent(timeline.lineAt(0L)!!))
        assertEquals(DesktopLyricsContent("No translation", null), desktopLyricsContent(timeline.lineAt(5_000L)!!))
        assertEquals(DesktopLyricsContent("Third line", "第三行"), desktopLyricsContent(timeline.lineAt(10_000L)!!))
    }

    @Test
    fun mainAndTranslation_switchOnTheSameLineTime() {
        val parsed = LyricsParser.parse(
            """
            [00:05.00]First line
            [00:05.00]第一行
            [00:10.00]Second line
            [00:10.00]第二行
            """.trimIndent(),
        )
        val timeline = LyricsTimeline.of(parsed.lines)

        assertEquals(
            DesktopLyricsContent("First line", "第一行"),
            desktopLyricsContent(timeline.lineAt(9_999L)!!),
        )
        assertEquals(
            DesktopLyricsContent("Second line", "第二行"),
            desktopLyricsContent(timeline.lineAt(10_000L)!!),
        )
    }

    @Test
    fun wordByWordLine_usesSentenceAndTranslation() {
        val parsed = LyricsParser.parse(
            """
            [00:10.00]<00:10.00>Hello <00:10.50>world<00:11.00>
            [00:10.00]你好世界
            """.trimIndent(),
        )
        val item = parsed.lines.single()
        val content = desktopLyricsContent(item)

        assertEquals("Hello world", content?.main)
        assertEquals("你好世界", content?.translation)
    }

    @Test
    fun amllMultipleTranslations_preferChinese() {
        val parsed = LyricsParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
                <body><div><p begin="1.0" end="2.0">
                    <span begin="1.0" end="2.0">Hello world</span>
                    <span ttm:role="x-translation" xml:lang="en">Hello world</span>
                    <span ttm:role="x-translation" xml:lang="zh-Hans">你好世界</span>
                </p></div></body>
            </tt>
            """.trimIndent(),
        )
        val content = desktopLyricsContent(parsed.lines.single())

        assertEquals("Hello world", content?.main)
        assertEquals("你好世界", content?.translation)
    }

    @Test
    fun longLine_isPreservedForViewToEllipsize() {
        val long = "This is a deliberately long English lyric line that should be ellipsized by the window"
        val parsed = LyricsParser.parse("[00:00.00]$long\n[00:00.00]这是一行很长的中文译文，窗口应该单独省略而不是把主行挤出屏幕")
        val content = desktopLyricsContent(parsed.lines.single())

        assertEquals(long, content?.main)
        assertEquals("这是一行很长的中文译文，窗口应该单独省略而不是把主行挤出屏幕", content?.translation)
    }

    @Test
    fun blankMainLine_returnsNullAndHidesWindow() {
        val item = LyricItem.NormalLyric(content = "   ", translation = "译文", time = 0L, key = "l1")

        assertNull(desktopLyricsContent(item))
    }

    @Test
    fun plainTextLyrics_areNotTreatedAsSyncedDesktopLine() {
        // 控制器只使用 isSynced 的解析结果；纯文本没有当前行时间，不能贴一行固定文字。
        val parsed = LyricsParser.parse("just a plain lyric\nsecond line")

        assertFalse(parsed.isSynced)
        assertEquals(2, parsed.lines.size)
    }
}
