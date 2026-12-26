package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem

/** YRC 逐字歌词解析器；格式与容错规则见 docs/LYRICS.md。 */
object YrcParser {

    /** 单行 YRC 行头：`[行开始时间,行持续时间]` 后紧跟逐字标记 `(...)`。 */
    private val LINE_HEADER = Regex("""^\[(\d+),(\d+)](\()""")

    /** 解析 YRC 文本为逐字歌词行；空文本/无合法行返回空列表，不抛异常。 */
    fun parseToLyricItems(yrcContent: String): List<LyricItem> {
        val lines = mutableListOf<LyricItem>()
        for (line in yrcContent.lineSequence()) {
            parseLine(line.trim(), lines.size)?.let(lines::add)
        }
        return lines
    }

    private fun parseLine(trimmed: String, index: Int): LyricItem.WordsLyric? {
        val header = LINE_HEADER.find(trimmed) ?: return null
        val lineStartTime = header.groupValues[1].toLongOrNull() ?: return null
        val lineDuration = header.groupValues[2].toLongOrNull() ?: return null

        val words = parseWords(trimmed, header.groups[3]!!.range.first, lineStartTime)
        if (words.isEmpty()) return null
        return LyricItem.WordsLyric(
            words = words,
            translation = emptyList(),
            startTime = lineStartTime,
            endTime = maxOf(lineStartTime + lineDuration, words.last().endTime),
            key = "${index}_$lineStartTime",
            content = words.joinToString("") { it.content }.takeIf { it.isNotBlank() },
        )
    }

    private fun parseWords(trimmed: String, first: Int, lineStartTime: Long): List<LyricItem.WordsLyric.WordWithTiming> {
        val words = mutableListOf<LyricItem.WordsLyric.WordWithTiming>()
        // 从第一个 '(' 开始扫描逐字标记
        var currentIndex = first
        while (currentIndex < trimmed.length) {
            val timeEnd = trimmed.indexOf(')', currentIndex)
            if (timeEnd == -1) break

            val times = trimmed.substring(currentIndex + 1, timeEnd).split(",")
            if (times.size < 2) break
            val startOffset = times[0].trim().toLongOrNull() ?: break
            val duration = times[1].trim().toLongOrNull() ?: break

            // 字文本：从 ')' 之后到下一个 '(' 之前
            val textStart = timeEnd + 1
            val textEnd = trimmed.indexOf('(', textStart).let { if (it < 0) trimmed.length else it }
            val text = trimmed.substring(textStart, textEnd)
            if (text.isNotEmpty()) {
                val start = lineStartTime + startOffset
                words += LyricItem.WordsLyric.WordWithTiming(text, start, maxOf(start, start + duration))
            }
            currentIndex = textEnd
        }
        return words
    }
}
