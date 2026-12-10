package com.wonderlandkid.biliaudio.data.net

internal object NetEaseLrc {
    private val timestamp = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,6}))?]""")
    private val credits = Regex("""^(作词|作曲|编曲|制作人)\s*[:：]""")

    fun merge(original: String, translation: String): String? {
        val mainLines = timedLines(original)
        if (mainLines.values.none { !credits.containsMatchIn(it) && !isInstrumentalNotice(it) }) return null
        val translations = timedLines(translation)
        return buildString {
            for ((time, line) in mainLines) {
                val (minutes, seconds, fraction) = time
                val tag = "[$minutes:$seconds.$fraction]"
                appendLine(tag + line)
                translations[time]?.let { appendLine(tag + it) }
            }
        }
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
