package com.wonderlandkid.biliaudio.data.model

import androidx.compose.runtime.Immutable

// 参考LMusic https://github.com/cy745/lmusic
@Immutable
sealed class LyricItem(
    open val time: Long = 0,
    open val key: String = "",
) : Comparable<LyricItem> {
    override fun compareTo(other: LyricItem): Int = time.compareTo(other.time)

    override fun toString(): String = "LyricItem(time=$time, key='$key')"

    @Immutable
    data class NormalLyric(
        val content: String,
        val translation: String? = null,
        override val time: Long,
        override val key: String,
        val translationVariants: List<WordsLyric.Translation> = emptyList(),
    ) : LyricItem()

    @Immutable
    data class WordsLyric(
        val words: List<WordWithTiming>,
        val translation: List<Translation>,
        val startTime: Long,
        val endTime: Long,
        override val key: String,
        /** Full main-line text, including un-timed text nodes. */
        val content: String? = null,
    ) : LyricItem(time = startTime) {

        @Immutable
        data class Translation(
            val content: String,
            val lang: String = "unknown",
            val words: List<WordWithTiming> = emptyList(),
        )

        @Immutable
        data class WordWithTiming(
            val content: String,
            val startTime: Long,
            val endTime: Long,
        ) : Comparable<WordWithTiming> {
            override fun compareTo(other: WordWithTiming): Int = startTime.compareTo(other.startTime)
        }
    }
}

fun List<LyricItem>.findPlayingIndex(time: Long): Int {
    if (isEmpty()) return Int.MAX_VALUE

    var low = 0
    var high = size - 1
    var result = Int.MAX_VALUE

    while (low <= high) {
        val mid = (low + high) ushr 1
        val midVal = get(mid).time

        when {
            midVal <= time -> {
                // 记录最后一个不晚于目标时间的索引。
                // 对于多个歌手同一时刻开始的歌词，这会稳定落到同组最后一行。
                result = mid
                low = mid + 1
            }

            midVal > time -> {
                high = mid - 1
            }

        }
    }

    return result
}

fun LyricItem.WordsLyric.getSentenceContent(): String =
    content?.takeIf { it.isNotBlank() } ?: words.joinToString(separator = "") { it.content }
