package com.wonderlandkid.biliaudio.data.net

internal object NetEaseLrc {
    private val timestamp = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,6}))?]""")
    private val credits = Regex("""^(作词|作曲|编曲|制作人)\s*[:：]""")

    fun merge(original: String, translation: String): String? {
        val mainLines = timedLines(original)
        if (mainLines.values.none { !credits.containsMatchIn(it) && !isInstrumentalNotice(it) }) return null
        val translations = align(mainLines.keys, timedLines(translation))
        return buildString {
            for ((time, line) in mainLines) {
                val (minutes, seconds, fraction) = time
                val tag = "[$minutes:$seconds.$fraction]"
                appendLine(tag + line)
                translations[time]?.let { appendLine(tag + it) }
            }
        }
    }

    private val Timestamp.ms get() = (minutes.toInt() * 60 + seconds.toInt()) * 1000 + fraction.toInt()

    private fun align(main: Set<Timestamp>, translated: Map<Timestamp, String>): Map<Timestamp, String> {
        if (translated.isEmpty()) return emptyMap()
        val times = main.sortedBy { it.ms }
        val rows = translated.keys.sortedBy { it.ms }
        // 仅在行数一致、偏移稳定且没有精确匹配时校正整份译文。
        val offset = if (times.size == rows.size && times.size >= 4 && times.none { it in translated }) {
            val delays = times.zip(rows) { a, b -> b.ms - a.ms }
            delays.first().takeIf { d ->
                kotlin.math.abs(d) <= 1500 && delays.all { kotlin.math.abs(it - d) <= 60 }
            } ?: 0
        } else 0
        val result = mutableMapOf<Timestamp, String>()
        for (row in rows) {
            val target = row.ms - offset
            val index = times.binarySearchBy(target) { it.ms }
            val closest = if (index >= 0) index else {
                val right = -index - 1
                val leftGap = times.getOrNull(right - 1)?.let { target - it.ms } ?: Int.MAX_VALUE
                val rightGap = times.getOrNull(right)?.let { it.ms - target } ?: Int.MAX_VALUE
                if (minOf(leftGap, rightGap) > 300 || leftGap == rightGap) continue
                if (leftGap < rightGap) right - 1 else right
            }
            val line = times[closest]
            if (row != line && line in translated) continue
            result.putIfAbsent(line, translated.getValue(row))
        }
        return result
    }

    private fun timedLines(raw: String): Map<Timestamp, String> = buildMap {
        raw.removePrefix("\uFEFF").lineSequence().forEach { line ->
            var remaining = line.trim()
            val times = buildList {
                while (true) {
                    val match = timestamp.matchAt(remaining, 0) ?: break
                    val (minutes, seconds, fraction) = match.destructured
                    add(Timestamp(minutes.toInt().toString(), seconds, fraction.take(3).padEnd(3, '0')))
                    remaining = remaining.substring(match.value.length).trimStart()
                }
            }
            if (remaining.isNotBlank()) {
                times.forEach { time ->
                    val previous = get(time)
                    if (previous == null || (credits.containsMatchIn(previous) && !credits.containsMatchIn(remaining))) {
                        put(time, remaining)
                    }
                }
            }
        }
    }

    private fun isInstrumentalNotice(line: String): Boolean =
        line.replace(" ", "").trimEnd('。', '！', '!', '~') in
            setOf("纯音乐，请欣赏", "纯音乐,请欣赏", "此歌曲为没有填词的纯音乐，请您欣赏")

    private data class Timestamp(val minutes: String, val seconds: String, val fraction: String)
}
