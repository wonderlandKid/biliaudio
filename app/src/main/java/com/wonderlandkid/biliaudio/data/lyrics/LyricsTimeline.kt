package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.findPlayingIndex

/**
 * 当前歌词行定位（播放页与桌面歌词共用，只做纯计算）。
 *
 * 行序沿用 [findPlayingIndex]：取最后一个 `time <= 目标时间` 的行；同一时间戳有多行时
 * 落到该组最后一行；首行之前返回 -1（无可显示行）。见 docs/DESKTOP_LYRICS_PLAN.md CP2。
 */
class LyricsTimeline private constructor(val lines: List<LyricItem>) {

    val isEmpty: Boolean get() = lines.isEmpty()

    /** 当前行下标；-1 = 首行之前或没有歌词。 */
    fun indexAt(timeMs: Long): Int {
        val index = lines.findPlayingIndex(timeMs)
        return if (index == Int.MAX_VALUE) -1 else index
    }

    fun lineAt(timeMs: Long): LyricItem? = lines.getOrNull(indexAt(timeMs))

    companion object {
        val Empty = LyricsTimeline(emptyList())

        fun of(lines: List<LyricItem>): LyricsTimeline =
            if (lines.isEmpty()) Empty else LyricsTimeline(lines.sortedBy { it.time })

        /**
         * 曲内位置叠加用户偏移得到用于定位的时间。
         *
         * 时长未知时只设下限（与播放页一致）；否则夹在 [0, durationMs]。
         */
        fun effectiveTimeMs(positionMs: Long, delayMs: Long, durationMs: Long): Long {
            val shifted = positionMs + delayMs
            return if (durationMs > 0L) shifted.coerceIn(0L, durationMs) else shifted.coerceAtLeast(0L)
        }
    }
}
