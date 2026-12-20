package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import kotlin.math.abs

// 参考 LMusic https://github.com/cy745/lmusic
object LrcParser {
    /** LRC 行时间标签：[mm:ss]、[mm:ss.x]、[mm:ss.xx] 等常见变体。 */
    private val REGEX_TIME = Regex("\\[(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,6}))?]")

    /** 增强型 LRC 的逐字时间标签。 */
    private val REGEX_TIME_EX = Regex("<(\\d{1,3}):(\\d{2})(?:\\.(\\d{1,6}))?>")

    /** 逐字时间戳相对行标签允许的最大偏差（毫秒），超过则按整体错位降级为普通行。 */
    private const val MAX_WORD_TIME_DEVIATION_MS = 1000L

    fun parse(lyric: String): List<LyricItem> {
        if (lyric.isBlank()) return emptyList()
        val entries = parseLrc(lyric)?.takeIf { it.isNotEmpty() } ?: return emptyList()

        // 相同时间的第二行作为第一行译文；同刻第 3 行及以后丢弃。
        return entries.groupBy { it.time }
            .toList()
            .sortedBy { it.first }
            .mapNotNull { (time, list) ->
                val first = list.getOrNull(0) ?: return@mapNotNull null
                val second = list.getOrNull(1) ?: return@mapNotNull first
                val translationText = when (second) {
                    is LyricItem.WordsLyric -> second.getSentenceContent()
                    is LyricItem.NormalLyric -> second.content
                }
                when (first) {
                    is LyricItem.WordsLyric -> first.copy(
                        translation = listOf(LyricItem.WordsLyric.Translation(translationText, "unknown")),
                    )

                    is LyricItem.NormalLyric -> first.copy(translation = translationText)
                }
            }.mapIndexed { index, item ->
                when (item) {
                    is LyricItem.WordsLyric -> item.copy(key = "$index${item.key}")
                    is LyricItem.NormalLyric -> item.copy(key = "$index${item.key}")
                }
            }
    }

    private fun parseLrc(lrcText: String): List<LyricItem>? {
        var lyricText = lrcText.trim()
        if (lyricText.isEmpty()) return null
        if (lyricText.startsWith("\uFEFF")) lyricText = lyricText.replace("\uFEFF", "")

        // Media Monkey 导出格式：Lyrics="......";
        if (lyricText.contains("Lyrics=\"")) {
            lyricText = lyricText.substringAfter("Lyrics=\"")
                .substringBeforeLast("\";")
        }

        return lyricText
            .split("\n")
            .mapNotNull { parseLine(it)?.takeIf { items -> items.isNotEmpty() } }
            .flatten()
            .sorted()
    }

    private fun parseLine(line: String): List<LyricItem>? {
        val lyricLine = line.trim { it <= ' ' }
        if (lyricLine.isEmpty()) return null

        var findResult = REGEX_TIME.findAll(lyricLine).toList()
        // 连续的前置时间标签表示同一句重复出现。正文中的方括号仍按逐字标签处理。
        if (findResult.size > 1 && findResult.first().range.first == 0 &&
            findResult.zipWithNext().all { (first, next) ->
                lyricLine.substring(first.range.last + 1, next.range.first).isBlank()
            }
        ) {
            val content = lyricLine.substring(findResult.last().range.last + 1)
            if (!REGEX_TIME_EX.containsMatchIn(content)) {
                if (content.isBlank()) return emptyList()
                return findResult.map { timeTagToTime(it.value) }.distinct().map { time ->
                    normalLyric(content, time)
                }
            }
        }

        // 增强型 LRC（[行时间]<逐字时间>...）整句时间取行标签，才能与同时间的翻译行配对。
        var lineTime: Long? = null
        var firstWordTagTime: Long? = null
        if (findResult.size == 1) {
            val wordTags = REGEX_TIME_EX.findAll(lyricLine).toList()
            if (wordTags.isNotEmpty()) {
                lineTime = timeTagToTime(findResult.first().value).takeIf { it >= 0 }
                firstWordTagTime = timeTagToTime(wordTags.first().value).takeIf { it >= 0 }
                findResult = wordTags
            }
        }
        if (findResult.isEmpty()) return null

        val textSplits = mutableListOf<LrcContentItem>()
        for (i in findResult.indices) {
            val item = findResult[i]
            textSplits.add(LrcContentItem.TimeTag(timeTagToTime(item.value)))

            val endIndex = findResult.getOrNull(i + 1)?.range?.first ?: (lyricLine.lastIndex + 1)
            val startIndex = item.range.last + 1
            if (startIndex <= endIndex) {
                val text = lyricLine.substring(startIndex, endIndex)
                if (text.isNotEmpty()) textSplits.add(LrcContentItem.Text(text))
            }
        }

        val words = textSplits.mapIndexedNotNull { index, item ->
            if (item !is LrcContentItem.Text) return@mapIndexedNotNull null
            val startTime = (textSplits.getOrNull(index - 1) as? LrcContentItem.TimeTag)
                ?.time ?: return@mapIndexedNotNull null
            val endTime = (textSplits.getOrNull(index + 1) as? LrcContentItem.TimeTag)
                ?.time ?: startTime
            LyricItem.WordsLyric.WordWithTiming(
                content = item.text,
                startTime = startTime,
                endTime = endTime,
            )
        }
        if (words.isEmpty()) return emptyList()
        val firstWord = words[0]
        val lastWord = words.last()

        // 整句时间优先取 [..] 行标签，否则退回第一个逐字时间。
        val sentenceTime = lineTime ?: firstWord.startTime
        if (words.size == 1 && firstWord.startTime == firstWord.endTime) {
            return listOf(normalLyric(firstWord.content, sentenceTime))
        }

        // 首个逐字标签已偏离行时间时视为整体错位，降级普通行，避免整句一直未唱。
        if (lineTime != null && firstWordTagTime != null &&
            abs(firstWordTagTime - lineTime) > MAX_WORD_TIME_DEVIATION_MS
        ) {
            return listOf(normalLyric(words.joinToString(separator = "") { it.content }, lineTime))
        }

        return listOf(
            LyricItem.WordsLyric(
                words = words,
                translation = emptyList(),
                startTime = sentenceTime,
                endTime = maxOf(lastWord.endTime, sentenceTime),
                key = "$sentenceTime",
            ),
        )
    }

    /**
     * 解析 `[mm:ss]` / `[mm:ss.xxx]` 和对应尖括号格式的时间标签。
     * 1～6 位小数统一换算到毫秒；不合法返回 -1。
     */
    fun timeTagToTime(str: String): Long {
        val timeMatcher = (REGEX_TIME.matchEntire(str) ?: REGEX_TIME_EX.matchEntire(str))
            ?.groupValues
            ?.takeIf { it.isNotEmpty() }
            ?: return -1L
        val min = timeMatcher.getOrNull(1)!!.toLong()
        val sec = timeMatcher.getOrNull(2)!!.toLong()
        val milString = timeMatcher.getOrNull(3).orEmpty()
        val mil = when (milString.length) {
            0 -> 0L
            1 -> milString.toLong() * 100
            2 -> milString.toLong() * 10
            3 -> milString.toLong()
            4 -> milString.toLong() / 10
            5 -> milString.toLong() / 100
            else -> milString.toLong() / 1000
        }
        return min * 60 * 1000 + sec * 1000 + mil
    }

    private fun normalLyric(content: String, time: Long) =
        LyricItem.NormalLyric(content = content, time = time, key = "$time")

    private sealed interface LrcContentItem {
        data class TimeTag(val time: Long) : LrcContentItem
        data class Text(val text: String) : LrcContentItem
    }
}
