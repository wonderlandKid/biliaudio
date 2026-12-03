package com.wonderlandkid.biliaudio.ui.player.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricFillProgressTest {
    @Test
    fun `word fill progresses linearly and clamps at both ends`() {
        assertEquals(0f, wordFillProgress(1_000, 2_000, 500), 0.0001f)
        assertEquals(0f, wordFillProgress(1_000, 2_000, 1_000), 0.0001f)
        assertEquals(0.5f, wordFillProgress(1_000, 2_000, 1_500), 0.0001f)
        assertEquals(1f, wordFillProgress(1_000, 2_000, 2_000), 0.0001f)
        assertEquals(1f, wordFillProgress(1_000, 2_000, 2_500), 0.0001f)
    }

    @Test
    fun `zero duration word is unsung until its end time`() {
        assertEquals(0f, wordFillProgress(1_000, 1_000, 999), 0.0001f)
        assertEquals(1f, wordFillProgress(1_000, 1_000, 1_000), 0.0001f)
    }

    @Test
    fun `line fill follows word progress and holds through gaps`() {
        val line = wordsLine(
            "ab" to 0L..1_000L,
            "cd" to 1_000L..2_000L,
        )
        assertEquals(0f, lyricLineFillFraction(line, 0), 0.0001f)
        assertEquals(0.25f, lyricLineFillFraction(line, 500), 0.0001f)
        assertEquals(0.5f, lyricLineFillFraction(line, 1_000), 0.0001f)
        assertEquals(0.75f, lyricLineFillFraction(line, 1_500), 0.0001f)
        assertEquals(1f, lyricLineFillFraction(line, 2_500), 0.0001f)
    }

    @Test
    fun `line fill holds during a word gap`() {
        val line = wordsLine(
            "ab" to 0L..500L,
            "cd" to 1_000L..2_000L,
        )
        assertEquals(0.5f, lyricLineFillFraction(line, 750), 0.0001f)
        assertEquals(0.5f, lyricLineFillFraction(line, 1_000), 0.0001f)
    }

    private fun wordsLine(vararg words: Pair<String, LongRange>): LyricItem.WordsLyric {
        val timed = words.map { (content, range) ->
            LyricItem.WordsLyric.WordWithTiming(
                content = content,
                startTime = range.first,
                endTime = range.last,
            )
        }
        return LyricItem.WordsLyric(
            words = timed,
            translation = emptyList(),
            startTime = timed.first().startTime,
            endTime = timed.last().endTime,
            key = "test",
        )
    }
}
