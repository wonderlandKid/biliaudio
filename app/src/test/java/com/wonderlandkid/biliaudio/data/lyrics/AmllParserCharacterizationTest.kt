package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllParserCharacterizationTest {

    @Test
    fun parseDetailed_returnsErrorForMalformedXml() {
        val result = AmllParser.parseDetailed(
            "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div></body></tt>",
        )

        assertTrue(result.items.isEmpty())
        assertNotNull(result.error)
    }

    @Test
    fun canParse_requiresNamespaceOrRoleMarker() {
        assertTrue(AmllParser.canParse("<tt xmlns=\"http://www.w3.org/ns/ttml\"></tt>"))
        assertTrue(AmllParser.canParse("<tt ttm:role=\"x\"></tt>"))
        assertFalse(AmllParser.canParse("<tt></tt>"))
        assertFalse(AmllParser.canParse("[00:01]plain"))
    }

    @Test
    fun metadata_separatesPlatformIdsAndRawPropertiesAndInfersLineTiming() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:amll="http://www.example.com/ns/amll">
                <head><metadata>
                    <ttm:title>Song</ttm:title>
                    <ttm:title> Song </ttm:title>
                    <amll:meta key="musicName" value="Meta Song" />
                    <amll:meta key="ncmMusicId" value="1" />
                    <amll:meta key="ncmMusicId" value="1" />
                    <amll:meta key="qqMusicId" value="2" />
                    <amll:meta key="custom" value="a" />
                    <amll:meta key="custom" value="a" />
                    <amll:meta key="isrc" value="TEST123" />
                    <amll:meta key="" value="ignored" />
                    <ttm:agent xml:id="v1" ttm:type="person" name="A" />
                    <ttm:agent xml:id="v2" type="person"><ttm:name>B</ttm:name></ttm:agent>
                </metadata></head>
                <body><div><p begin="1.0" end="2.0">
                    <span begin="1.0" end="1.5">Hello</span>
                </p></div></body>
            </tt>
        """.trimIndent()

        val result = AmllParser.parseDetailed(content)

        assertNull(result.error)
        assertEquals("Line", result.metadata.timingMode)
        assertEquals(listOf("Song", "Meta Song"), result.metadata.title)
        assertEquals(listOf("TEST123"), result.metadata.isrc)
        assertEquals(
            mapOf("ncmMusicId" to listOf("1"), "qqMusicId" to listOf("2")),
            result.metadata.platformIds,
        )
        assertEquals(mapOf("custom" to listOf("a")), result.metadata.rawProperties)
        assertEquals(listOf("v1", "v2"), result.metadata.agents.map { it.id })
        assertEquals(listOf("person", "person"), result.metadata.agents.map { it.type })
        assertEquals(listOf("A", "B"), result.metadata.agents.map { it.name })
    }

    @Test
    fun timing_resolvesEarlierChildStartAndInheritedRanges() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml">
                <body begin="10.0" dur="5.0"><div>
                    <p begin="5.0" dur="1.0">
                        <span begin="2.0" dur="0.5">Early</span>
                        <span end="5.5">Tail</span>
                    </p>
                    <p begin="0" end="1.0">
                        <span begin="14.0" end="14.5">Zero</span>
                    </p>
                </div></body>
            </tt>
        """.trimIndent()

        val lines = AmllParser.parse(content)

        assertEquals(2, lines.size)
        val first = lines[0] as LyricItem.WordsLyric
        assertEquals(2_000L, first.startTime)
        assertEquals(6_000L, first.endTime)
        assertEquals(listOf("Early", "Tail"), first.words.map { it.content })
        assertEquals(listOf(2_000L, 5_000L), first.words.map { it.startTime })
        assertEquals(listOf(2_500L, 5_500L), first.words.map { it.endTime })
        val second = lines[1] as LyricItem.WordsLyric
        assertEquals(14_000L, second.startTime)
        assertEquals(14_500L, second.endTime)
    }

    @Test
    fun sidecars_collectMainAndBackgroundTranslationsAndTransliterations() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
                <head><metadata>
                    <ttm:agent xml:id="v1" />
                    <iTunesMetadata>
                        <translation xml:lang="zh"><text for="L1">主译<span ttm:role="x-bg">背译</span></text></translation>
                        <transliteration><text for="L1"><span>Ha</span><span>lo</span><span ttm:role="x-bg"><span>bo</span></span></text></transliteration>
                    </iTunesMetadata>
                </metadata></head>
                <body><div ttm:agent="v1"><p begin="1.0" end="3.0" itunes:key="L1">
                    <span begin="1.0" end="1.5">Hel</span>
                    <span begin="1.5" end="2.0">lo</span>
                    <span ttm:role="x-translation" xml:lang="en">Hi</span>
                    <span ttm:role="x-roman">He</span>
                    <span ttm:role="x-bg" begin="2.0" end="2.5">
                        <span begin="2.0" end="2.5">(ah)</span>
                    </span>
                </p></div></body>
            </tt>
        """.trimIndent()

        val line = AmllParser.parse(content).single() as LyricItem.WordsLyric

        assertEquals(listOf("Hi", "主译"), line.translation.map { it.content })
        assertTrue(line.translation.all { !it.isBackground })
        assertEquals(listOf("He", "Halo"), line.transliterations.map { it.content })
        assertEquals(listOf("Ha", "lo"), line.words.map { it.phonetic })
        assertEquals("He", line.phonetic)
        assertEquals(listOf("v1"), line.agents.map { it.id })

        val accompaniment = line.accompaniment.single()
        assertEquals("ah", accompaniment.words.single().content)
        assertEquals(listOf("背译"), accompaniment.translation.map { it.content })
        assertTrue(accompaniment.translation.all { it.isBackground })
        assertEquals(listOf("bo"), accompaniment.transliterations.map { it.content })
        assertEquals("bo", accompaniment.phonetic)
        assertEquals(listOf("v1"), accompaniment.agents.map { it.id })
    }

    @Test
    fun plainTimedLine_keepsTranslationAgentAndSongPart() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
                <head><metadata><ttm:agent type="person" xml:id="v1" /></metadata></head>
                <body><div itunes:songPart="Chorus"><p begin="1.0" end="2.0" itunes:key="L1" ttm:agent="v1">
                    Hello
                    <span ttm:role="x-translation" xml:lang="zh">译文</span>
                </p></div></body>
            </tt>
        """.trimIndent()

        val line = AmllParser.parse(content).single() as LyricItem.NormalLyric

        assertEquals("Hello", line.content)
        assertEquals("译文", line.translation)
        assertEquals(1_000L, line.time)
        assertEquals("v1", line.agent)
        assertEquals(listOf("v1"), line.agents.map { it.id })
        assertEquals("Chorus", line.songPart)
        assertEquals(1, line.blockIndex)
        assertEquals("0:L1", line.key)
        assertEquals("译文", line.translationVariants.single().content)
    }

    @Test
    fun rubyWithoutTiming_fallsBackToPlainText() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:tts="http://www.w3.org/ns/ttml#styling">
                <body><div><p begin="1.0" end="2.0">
                    <span tts:ruby="container">
                        <span tts:ruby="base">詞</span>
                    </span>
                </p></div></body>
            </tt>
        """.trimIndent()

        val line = AmllParser.parse(content).single() as LyricItem.NormalLyric

        assertEquals("詞", line.content)
        assertEquals(1_000L, line.time)
    }
}
