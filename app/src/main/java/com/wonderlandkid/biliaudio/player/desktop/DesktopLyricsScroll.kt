package com.wonderlandkid.biliaudio.player.desktop

internal data class DesktopLyricsScrollWord(
    val startMs: Long,
    val endMs: Long,
    val endFraction: Float,
)

/** 将播放时间映射到横向行程；逐字歌词在词间停顿时保持位置。 */
internal class DesktopLyricsScroll(
    private val startMs: Long,
    val endMs: Long,
    private val words: List<DesktopLyricsScrollWord>,
) {
    fun fractionAt(timeMs: Long): Float {
        if (timeMs <= startMs) return 0f
        if (timeMs >= endMs) return 1f
        if (words.isEmpty()) {
            val holdMs = minOf(250L, (endMs - startMs) / 10)
            return fractionBetween(timeMs, startMs + holdMs, endMs - holdMs)
        }
        val search = words.binarySearch { it.endMs.compareTo(timeMs) }
        val nextIndex = if (search >= 0) search else -search - 1
        val previous = words.getOrNull(nextIndex - 1)
        val next = words.getOrNull(nextIndex)
        val from = previous?.endFraction ?: 0f
        val to = next?.endFraction ?: 1f
        val fraction = fractionBetween(
            timeMs,
            next?.startMs ?: previous?.endMs ?: startMs,
            next?.endMs ?: endMs,
        )
        return from + (to - from) * fraction
    }

    private fun fractionBetween(timeMs: Long, fromMs: Long, toMs: Long): Float {
        if (timeMs >= toMs) return 1f
        if (timeMs <= fromMs) return 0f
        return (timeMs - fromMs).toFloat() / (toMs - fromMs)
    }
}
