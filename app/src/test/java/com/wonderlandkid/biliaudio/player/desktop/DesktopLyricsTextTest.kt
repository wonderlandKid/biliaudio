package com.wonderlandkid.biliaudio.player.desktop

import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopLyricsTextTest {

    @Test
    fun mainAndTranslationChangeTogetherAndMissingTranslationCollapses() {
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

        assertEquals(DesktopLyricsContent("First line", "第一行"), desktopLyricsContent(timeline.lineAt(4_999L)!!))
        assertEquals(DesktopLyricsContent("No translation", null), desktopLyricsContent(timeline.lineAt(5_000L)!!))
        assertEquals(DesktopLyricsContent("Third line", "第三行"), desktopLyricsContent(timeline.lineAt(10_000L)!!))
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
    fun blankMainLine_returnsNullAndHidesWindow() {
        val item = LyricItem.NormalLyric(content = "   ", translation = "译文", time = 0L, key = "l1")

        assertNull(desktopLyricsContent(item))
    }

}
