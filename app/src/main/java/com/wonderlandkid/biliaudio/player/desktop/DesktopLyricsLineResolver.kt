package com.wonderlandkid.biliaudio.player.desktop

import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.lyrics.LyricsUiState

internal data class DesktopLine(
    val trackId: Long,
    val item: LyricItem,
    val content: DesktopLyricsContent,
    val endMs: Long,
)

/**
 * 桌面歌词当前行解析与解析/时间轴缓存。
 *
 * 缓存跨窗口显示周期保留：同一份 [ParsedLyrics] 只建一次时间轴，同一行只做一次译文/内容提取。
 */
internal class DesktopLyricsLineResolver {

    private var parsedCache: ParsedLyrics? = null
    private var timelineCache: LyricsTimeline = LyricsTimeline.Empty
    private var cachedItem: LyricItem? = null
    private var cachedContent: DesktopLyricsContent? = null

    fun currentLine(playback: PlaybackState, lyrics: LyricsUiState, timeMs: Long): DesktopLine? {
        val track = playback.currentTrack ?: return null
        if (lyrics.trackId != track.id || lyrics.suppressed) return null
        val parsed = lyrics.parsed ?: return null
        if (!parsed.isSynced || parsed.lines.isEmpty()) return null
        val timeline = timelineFor(parsed)
        val index = timeline.indexAt(timeMs)
        val item = timeline.lines.getOrNull(index) ?: return null
        val content = contentFor(item) ?: return null
        val nextTime = timeline.lines.getOrNull(index + 1)?.time
        val trackEnd = playback.trackDurationMs.takeIf { it > 0L }?.let { duration ->
            LyricsTimeline.effectiveTimeMs(duration, lyrics.delayMs, duration)
        }
        val endMs = when {
            nextTime != null && trackEnd != null -> minOf(nextTime, trackEnd)
            nextTime != null -> nextTime
            trackEnd != null -> trackEnd
            else -> maxOf(item.time + DEFAULT_LAST_LINE_MS, (item as? LyricItem.WordsLyric)?.endTime ?: 0L)
        }
        return DesktopLine(track.id, item, content, endMs.coerceAtLeast(item.time))
    }

    /** 同一行持续数秒时避免每个播放状态 tick 重做译文选择和内容模型。 */
    private fun contentFor(item: LyricItem): DesktopLyricsContent? {
        if (item === cachedItem) return cachedContent
        val content = desktopLyricsContent(item)
        cachedItem = item
        cachedContent = content
        return content
    }

    private fun timelineFor(parsed: ParsedLyrics): LyricsTimeline {
        if (parsed !== parsedCache) {
            parsedCache = parsed
            timelineCache = LyricsTimeline.of(parsed.lines)
        }
        return timelineCache
    }

    private companion object {
        const val DEFAULT_LAST_LINE_MS = 4_000L
    }
}
