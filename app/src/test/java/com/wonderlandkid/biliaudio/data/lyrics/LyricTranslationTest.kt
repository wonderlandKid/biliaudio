package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricTranslationTest {

    @Test
    fun normalLyric_usesTranslationField() {
        val item = LyricItem.NormalLyric(
            content = "I loved you most",
            translation = "我最爱你",
            time = 1_000L,
            key = "l1",
        )

        assertEquals("I loved you most", item.lyricMainText())
        assertEquals("我最爱你", item.preferredTranslation())
    }

    @Test
    fun normalLyric_withoutTranslation_returnsNull() {
        val item = LyricItem.NormalLyric(content = "Instrumental", time = 0L, key = "l1")

        assertNull(item.preferredTranslation())
    }

    @Test
    fun blankTranslation_isTreatedAsMissing() {
        val item = LyricItem.NormalLyric(
            content = "Hello",
            translation = "   ",
            time = 0L,
            key = "l1",
        )

        assertNull(item.preferredTranslation())
    }

    @Test
    fun wordsLyric_usesFirstUsableTranslation() {
        val item = words(
            translations = listOf(
                translation("  ", "zh"),
                translation("你好世界", "zh-Hans"),
            ),
        )

        assertEquals("Hello world", item.lyricMainText())
        assertEquals("你好世界", item.preferredTranslation())
    }

    @Test
    fun multipleVariants_preferChineseRegardlessOfOrder() {
        val item = normal(
            variants = listOf(
                translation("Bonjour le monde", "fr"),
                translation("Hello world", "en"),
                translation("你好世界", "zh-Hans"),
            ),
        )

        assertEquals("你好世界", item.preferredTranslation())
    }

    @Test
    fun multipleVariants_withoutChinese_useFirstAvailable() {
        val item = normal(
            variants = listOf(
                translation("Bonjour le monde", "fr"),
                translation("Hello world", "en"),
            ),
        )

        assertEquals("Bonjour le monde", item.preferredTranslation())
    }

    @Test
    fun ChineseLanguageTags_areRecognizedInCommonForms() {
        listOf("zh", "zh-CN", "zh_Hant", "cmn", "yue", "chi", "zho").forEach { lang ->
            val item = normal(
                variants = listOf(
                    translation("first", "en"),
                    translation("中文", lang),
                ),
            )
            assertEquals(lang, "中文", item.preferredTranslation())
        }
    }

    @Test
    fun chineseAnnotation_survivesDeduplicationOfSameContent() {
        val item = normal(
            variants = listOf(
                translation("Hello", "en"),
                translation("你好", "unknown"),
                translation("你好", "zh-Hans"),
            ),
        )

        assertEquals("你好", item.preferredTranslation())
    }

    @Test
    fun wordsLyric_variantsWithoutChinese_useFirst() {
        val item = words(
            translations = listOf(
                translation("english", "en"),
                translation("français", "fr"),
            ),
        )

        assertEquals("english", item.preferredTranslation())
    }

    @Test
    fun duplicateVariants_areDeduplicatedBeforeSelection() {
        val item = normal(
            variants = listOf(
                translation("same", "en"),
                translation("same", "zh"),
            ),
        )

        assertEquals("same", item.preferredTranslation())
    }

    @Test
    fun lrcSameTimestampSecondLine_isTranslation() {
        val parsed = LrcParser.parse(
            """
            [00:17.65]Not only the wine of last night
            [00:17.65]何止是昨晚的酒
            """.trimIndent(),
        )
        val item = parsed.single() as LyricItem.NormalLyric

        assertEquals("Not only the wine of last night", item.lyricMainText())
        assertEquals("何止是昨晚的酒", item.preferredTranslation())
    }

    private fun normal(variants: List<LyricItem.WordsLyric.Translation>): LyricItem.NormalLyric =
        LyricItem.NormalLyric(
            content = "Hello world",
            translation = variants.firstOrNull()?.content,
            time = 0L,
            key = "l1",
            translationVariants = variants,
        )

    private fun words(
        translations: List<LyricItem.WordsLyric.Translation>,
    ): LyricItem.WordsLyric =
        LyricItem.WordsLyric(
            words = listOf(
                LyricItem.WordsLyric.WordWithTiming("Hello ", 0L, 500L),
                LyricItem.WordsLyric.WordWithTiming("world", 500L, 1_000L),
            ),
            translation = translations,
            startTime = 0L,
            endTime = 1_000L,
            key = "l1",
            translationVariants = translations,
        )

    private fun translation(
        content: String,
        lang: String,
    ): LyricItem.WordsLyric.Translation =
        LyricItem.WordsLyric.Translation(content = content, lang = lang)
}
