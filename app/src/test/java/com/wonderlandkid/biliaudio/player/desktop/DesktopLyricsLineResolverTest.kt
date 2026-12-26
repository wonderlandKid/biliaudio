package com.wonderlandkid.biliaudio.player.desktop

import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.lyrics.LyricsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DesktopLyricsLineResolverTest {

    @Test
    fun currentLine_switchesAtNextLineAndUsesTrackEnd() {
        val track = track()
        val parsed = LyricsParser.parse(
            """
            [00:00.00]第一行
            [00:00.00]译文一
            [00:05.00]第二行
            [00:10.00]第三行
            """.trimIndent(),
        )
        val resolver = DesktopLyricsLineResolver()
        val lyrics = LyricsUiState(trackId = track.id, parsed = parsed)
        val playback = playback(track, trackDurationMs = 12_000L)

        val first = resolver.currentLine(playback, lyrics, 4_999L)!!
        assertEquals("第一行", first.content.main)
        assertEquals("译文一", first.content.translation)
        assertEquals(5_000L, first.endMs)

        val second = resolver.currentLine(playback, lyrics, 5_000L)!!
        assertEquals("第二行", second.content.main)
        assertNull(second.content.translation)
        assertEquals(10_000L, second.endMs)

        val third = resolver.currentLine(playback, lyrics, 10_000L)!!
        assertEquals("第三行", third.content.main)
        assertEquals(12_000L, third.endMs)
    }

    @Test
    fun currentLine_appliesDelayToTrackEndBoundary() {
        val track = track()
        val parsed = LyricsParser.parse(
            """
            [00:00.00]第一行
            [00:05.00]第二行
            [00:10.00]第三行
            """.trimIndent(),
        )
        val resolver = DesktopLyricsLineResolver()
        val lyrics = LyricsUiState(trackId = track.id, parsed = parsed, delayMs = -1_000L)
        val playback = playback(track, trackDurationMs = 12_000L)

        assertEquals(10_000L, resolver.currentLine(playback, lyrics, 5_000L)!!.endMs)
        assertEquals(11_000L, resolver.currentLine(playback, lyrics, 10_000L)!!.endMs)
        assertEquals(
            8_500L,
            resolver.currentLine(playback(track, 9_500L), lyrics, 5_000L)!!.endMs,
        )
    }

    @Test
    fun currentLine_lastLineUsesDefaultDurationOrWordEnd() {
        val track = track()
        val normal = ParsedLyrics(
            lines = listOf(LyricItem.NormalLyric(content = "尾行", time = 1_000L, key = "n")),
            isSynced = true,
        )
        val playback = playback(track, trackDurationMs = 0L)
        val normalLine = DesktopLyricsLineResolver().currentLine(
            playback,
            LyricsUiState(trackId = track.id, parsed = normal),
            1_000L,
        )!!
        assertEquals("尾行", normalLine.content.main)
        assertEquals(5_000L, normalLine.endMs)

        val words = ParsedLyrics(
            lines = listOf(
                LyricItem.WordsLyric(
                    words = listOf(
                        LyricItem.WordsLyric.WordWithTiming("词句", 1_000L, 9_000L),
                    ),
                    translation = emptyList(),
                    startTime = 1_000L,
                    endTime = 9_000L,
                    key = "w",
                ),
            ),
            isSynced = true,
        )
        val wordLine = DesktopLyricsLineResolver().currentLine(
            playback,
            LyricsUiState(trackId = track.id, parsed = words),
            1_000L,
        )!!
        assertEquals("词句", wordLine.content.main)
        assertEquals(9_000L, wordLine.endMs)
    }

    @Test
    fun currentLine_rejectsMismatchSuppressedUnsyncedAndBlankLines() {
        val track = track()
        val parsed = LyricsParser.parse("[00:00.00]行")
        val resolver = DesktopLyricsLineResolver()
        val playback = playback(track, 10_000L)

        assertNull(
            resolver.currentLine(
                playback,
                LyricsUiState(trackId = track.id + 1, parsed = parsed),
                0L,
            ),
        )
        assertNull(
            resolver.currentLine(
                playback,
                LyricsUiState(trackId = track.id, parsed = parsed, suppressed = true),
                0L,
            ),
        )
        assertNull(
            resolver.currentLine(
                playback,
                LyricsUiState(trackId = track.id, parsed = parsed.copy(isSynced = false)),
                0L,
            ),
        )
        assertNull(
            resolver.currentLine(
                playback,
                LyricsUiState(trackId = track.id, parsed = null),
                0L,
            ),
        )
        val blank = ParsedLyrics(
            lines = listOf(LyricItem.NormalLyric(content = "   ", time = 0L, key = "b")),
            isSynced = true,
        )
        assertNull(
            resolver.currentLine(
                playback,
                LyricsUiState(trackId = track.id, parsed = blank),
                0L,
            ),
        )
    }

    private fun track(id: Long = 7L) = Track(
        id = id,
        uid = "t$id",
        albumId = 1L,
        index = 0,
        title = "标题",
        startMs = 0L,
        endMs = 10_000L,
    )

    private fun playback(track: Track, trackDurationMs: Long): PlaybackState {
        val timed = track.copy(endMs = track.startMs + trackDurationMs)
        val entry = QueueEntry(timed, track.albumId, "", "", "", albumDurationMs = timed.endMs)
        return PlaybackState(queue = listOf(entry), currentIndex = 0)
    }
}
