package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimelineTest {

    private fun line(time: Long, content: String = "line-$time"): LyricItem =
        LyricItem.NormalLyric(content = content, time = time, key = "t$time")

    @Test
    fun of_sortsLinesByTime() {
        val timeline = LyricsTimeline.of(listOf(line(3_000), line(1_000), line(2_000)))

        assertEquals(listOf(1_000L, 2_000L, 3_000L), timeline.lines.map { it.time })
    }

    @Test
    fun indexAt_switchesAtEachStartAndKeepsTheLastLine() {
        val timeline = LyricsTimeline.of(listOf(line(1_000), line(2_000)))
        val cases = listOf(999L to -1, 1_000L to 0, 1_999L to 0, 2_000L to 1, 9_999L to 1)
        for ((time, index) in cases) {
            assertEquals("time=$time", index, timeline.indexAt(time))
        }
        assertNull(timeline.lineAt(999))
    }

    @Test
    fun indexAt_sameTimestamp_usesLastOfGroup() {
        val timeline = LyricsTimeline.of(listOf(line(1_000, "a"), line(1_000, "b"), line(2_000)))

        assertEquals(1, timeline.indexAt(1_000))
        assertEquals("b", (timeline.lineAt(1_000) as LyricItem.NormalLyric).content)
    }

    @Test
    fun empty_hasNoLine() {
        assertTrue(LyricsTimeline.Empty.isEmpty)
        assertEquals(-1, LyricsTimeline.Empty.indexAt(1_000))
        assertNull(LyricsTimeline.Empty.lineAt(1_000))
    }

    @Test
    fun effectiveTime_appliesPositiveAndNegativeOffset() {
        assertEquals(2_300L, LyricsTimeline.effectiveTimeMs(2_000, 300, 10_000))
        assertEquals(1_700L, LyricsTimeline.effectiveTimeMs(2_000, -300, 10_000))
    }

    @Test
    fun effectiveTime_clampsUpperBoundOnlyForKnownDuration() {
        assertEquals(0L, LyricsTimeline.effectiveTimeMs(-500, 0, 10_000))
        assertEquals(0L, LyricsTimeline.effectiveTimeMs(200, -500, 10_000))
        assertEquals(10_000L, LyricsTimeline.effectiveTimeMs(9_800, 500, 10_000))

        assertEquals(0L, LyricsTimeline.effectiveTimeMs(100, -500, 0))
        assertEquals(9_900L, LyricsTimeline.effectiveTimeMs(9_800, 100, 0))
    }
}
