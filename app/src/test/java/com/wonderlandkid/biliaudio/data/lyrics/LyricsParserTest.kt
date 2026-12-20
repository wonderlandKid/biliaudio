package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {

    // ---------------- parse: 格式识别 ----------------

    @Test
    fun parse_detectsLrc() {
        val parsed = LyricsParser.parse("[00:01.00]第一句\n[00:02.50]第二句")

        assertNull(parsed.parseError)
        assertTrue(parsed.isSynced)
        assertEquals(2, parsed.lines.size)
        val first = parsed.lines[0] as LyricItem.NormalLyric
        assertEquals("第一句", first.content)
        assertEquals(1000L, first.time)
    }

    @Test
    fun parse_detectsYrc() {
        val yrc = "[0,268](0,23,0)作(23,23,0)词"

        val parsed = LyricsParser.parse(yrc)

        assertNull(parsed.parseError)
        assertTrue(parsed.isSynced)
        assertEquals(1, parsed.lines.size)
        assertTrue(parsed.lines.single() is LyricItem.WordsLyric)
    }

    @Test
    fun parse_detectsAmllTtml() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
                <p begin="00:04.000" end="00:05.000">Plain line</p>
            </div></body></tt>
        """.trimIndent()

        val parsed = LyricsParser.parse(ttml)

        assertNull(parsed.parseError)
        assertTrue(parsed.isSynced)
        assertEquals(1, parsed.lines.size)
        val line = parsed.lines.single() as LyricItem.NormalLyric
        assertEquals("Plain line", line.content)
        assertEquals(4000L, line.time)
    }

    @Test
    fun parse_plainTextFallsBackToStaticLines() {
        val raw = "第一行\n\n  第二行  \n第三行"

        val parsed = LyricsParser.parse(raw)

        assertNull(parsed.parseError)
        assertFalse(parsed.isSynced)
        assertEquals(3, parsed.lines.size)
        assertEquals(listOf("第一行", "第二行", "第三行"), parsed.lines.map {
            (it as LyricItem.NormalLyric).content
        })
        assertTrue(parsed.lines.all { it.time == 0L })
        assertEquals("plain_0", parsed.lines.first().key)
    }

    @Test
    fun malformedInputReturnsAnErrorWithoutLines() {
        val invalid = mapOf(
            "空白" to "  \n\t ",
            "XML 未闭合" to "<?xml version=\"1.0\"?><tt><body><div><p>",
            "YRC 缺少字文本" to "[0,100](0,50,0)",
        )
        for ((reason, raw) in invalid) {
            val parsed = LyricsParser.parse(raw)
            assertTrue(reason, parsed.isEmpty)
            assertFalse(reason, parsed.isSynced)
            assertFalse(reason, parsed.parseError.isNullOrBlank())
        }
    }

    @Test
    fun detectFormat_classifiesAllSupportedFormats() {
        assertEquals(LyricsParser.Format.AMLL_TTML, LyricsParser.detectFormat("<tt xmlns=\"x\"></tt>"))
        assertEquals(LyricsParser.Format.AMLL_TTML, LyricsParser.detectFormat("<?xml version=\"1.0\"?><tt/>"))
        assertEquals(LyricsParser.Format.YRC, LyricsParser.detectFormat("[0,268](0,23,0)作"))
        assertEquals(LyricsParser.Format.LRC, LyricsParser.detectFormat("[00:01.00]hi"))
        assertEquals(LyricsParser.Format.PLAIN_TEXT, LyricsParser.detectFormat("没有时间轴的一行歌词"))
    }

    @Test
    fun parse_handlesBomPrefixedLrc() {
        val parsed = LyricsParser.parse("\uFEFF[00:01.00]带 BOM 的歌词")

        assertTrue(parsed.isSynced)
        assertEquals(1, parsed.lines.size)
        assertEquals("带 BOM 的歌词", (parsed.lines.single() as LyricItem.NormalLyric).content)
    }

    // ---------------- isValid: 本地导入校验 ----------------

    @Test
    fun localFilesAcceptSupportedExtensionsRegardlessOfCase() {
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="1">hi</p></div></body></tt>"""
        val valid = mapOf(
            "song.lrc" to "[00:01.00]hi",
            "SONG.LRC" to "[00:01.00]hi",
            "song.yrc" to "[0,100](0,50,0)好",
            "song.ttml" to ttml,
            "song.xml" to ttml,
            "song.TTML2" to ttml,
            "song.txt" to "任意一句\n另一句",
            "没有扩展名" to "任意一句",
        )
        for ((name, raw) in valid) assertTrue(name, LyricsParser.isValid(raw, name))
    }

    @Test
    fun localFilesRejectEmptyMismatchedOrUnknownFormats() {
        val invalid = listOf(
            "song.lrc" to "没有时间轴",
            "song.yrc" to "[00:01.00]hi",
            "song.ttml" to "plain text",
            "song.ass" to "[00:01.00]hi",
            "song.txt" to "",
            "song.txt" to "   \n ",
        )
        for ((name, raw) in invalid) assertFalse("$name length=${raw.length}", LyricsParser.isValid(raw, name))
    }
}
