package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import kotlin.math.abs

/** 版本冲突和低可信结果仅供手选，自动匹配和面板共用排序。见 docs/LYRICS.md。 */
object LyricsMatcher {
    private const val DURATION_TOLERANCE_MS = 3_000L
    private const val DURATION_MAX_MS = 20_000L

    /** 包住整个歌名的引号/书名号：只去壳、保留内容（`《晴天》` → `晴天`）。 */
    private val TITLE_QUOTES = Regex("""[《》「」『』“”‘’]""")

    private val editions = listOf(
        """\bremix\b|混音版""", """\bacoustic\b|不插电|不插電""",
        """\binstrumental\b|\boff\s*vocal\b|伴奏|纯音乐|純音樂""",
        """\bdemo\b|小样|小樣""", """\bradio[ -]+edit\b""", """\bcover\b|翻唱""",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    private val part = Regex("""\b(?:part|pt)\.?\s*(\d+|[ivx]+)\b""", RegexOption.IGNORE_CASE)

    private fun edition(raw: String): Pair<List<Boolean>, String?> {
        val text = toHalfWidth(raw).lowercase()
        return editions.map { it.containsMatchIn(text) } to part.find(text)?.groupValues?.get(1)
    }

    private val LIVE_MARKER = Regex("""\blive\b(?=\s*(?:$|[)\]】,，:：-])|\s+(?:at|on|in|from|version|acoustic|\d{4})\b)|现场|現場|演唱会|演唱會|演奏会|演奏會""", RegexOption.IGNORE_CASE)

    fun isLive(raw: String): Boolean = LIVE_MARKER.containsMatchIn(toHalfWidth(raw))

    fun liveBaseTitle(raw: String): String =
        LIVE_MARKER.replace(BRACKET_SEGMENT.replace(raw, " "), " ").trim().ifBlank { raw }

    /** 标注类括号片段（全角/半角）：整段去掉，如 `(Live)`、`（伴奏）`、`[Remix]`、`【】`。 */
    private val BRACKET_SEGMENT = Regex("""[\(（\[【<][^\(）\)\[\]【】<>]*[\)）\]】>]""")

    /** `feat.` / `ft.` / `featuring` 及其之后的内容（合作歌手信息不参与匹配）。 */
    private val FEAT_SEGMENT = Regex("""\b(?:feat|ft|featuring)\.?\s.*""", RegexOption.IGNORE_CASE)

    /** 常见英文版本/噪音词。 */
    private val LATIN_NOISE = Regex(
        """\b(?:live|remix|cover|instrumental|off\s*vocal|acoustic|version|ver|mv|official|audio|lyrics|studio)\b""",
        RegexOption.IGNORE_CASE,
    )

    /** 常见中文版本/噪音词。 */
    private val CJK_NOISE = Regex(
        """(伴奏|纯音乐|纯音樂|现场版|現場版|live版|翻唱|完整版|高音质|高音質|动态歌词|動態歌詞|""" +
            """无损|無損|抖音版|片段|剪辑版|剪輯版|升调|升調|降调|降調|dj版|女声版|男声版|原唱)""",
        RegexOption.IGNORE_CASE,
    )

    internal data class Ranking(val candidates: List<OnlineLyricCandidate>, val best: OnlineLyricCandidate?)
    private data class Match(val song: OnlineLyricCandidate, val automatic: Boolean, val score: Double)

    internal fun rank(
        candidates: Collection<OnlineLyricCandidate>,
        title: String,
        durationMs: Long,
        live: Boolean = isLive(title),
        albumTitle: String = "",
        artist: String = "",
        quality: Map<Long, Int> = emptyMap(),
    ): Ranking {
        val target = normalizeTitle(title)
        if (target.isEmpty()) return Ranking(candidates.toList(), null)
        val album = normalizeAlbum(albumTitle)
        val singer = normalizeAlbum(artist)
        val version = edition(title)
        val matches = candidates.mapNotNull { song ->
            if (song.rawLyrics.isBlank()) return@mapNotNull null
            val name = normalizeTitle(song.name)
            if (name.isEmpty()) return@mapNotNull null
            val credit = normalizeAlbum(song.artist)
            val exact = name == target
            val tagged = credit.isNotEmpty() && (name == target + credit || target == name + credit ||
                name == credit + target || target == credit + name)
            if (!exact && !tagged && !name.contains(target) && !target.contains(name) &&
                similarity(target, name) < 0.6) return@mapNotNull null

            val sameArtist = singer.isNotEmpty() && (singer == credit ||
                song.artist.split('/', '、', ';').any { normalizeAlbum(it) == singer })
            val sameAlbum = album.isNotEmpty() && album == normalizeAlbum(song.album)
            val sameVersion = live == (isLive(song.name) || isLive(song.album)) && version == edition(song.name)
            val diff = durationDifferenceMs(song.durationSec, durationMs)
            val close = diff != null && diff <= DURATION_TOLERANCE_MS
            // B 站艺术家可能是上传者。歌手冲突时要求专辑和时长共同佐证。
            val artistOk = singer.isEmpty() || credit.isEmpty() || sameArtist || (sameAlbum && close)
            val automatic = sameVersion && artistOk && (diff == null || diff <= DURATION_MAX_MS) &&
                (exact || (tagged && close))
            var score = durationScore(diff)
            if (exact) score += 100 else if (tagged) score += 85
            if (sameVersion) score += 50
            if (sameArtist) score += 24
            if (sameAlbum && (close || diff == null)) score += 15
            if (live && diff != null) score -= diff / 10_000.0
            Match(song, automatic, score)
        }.sortedWith(compareByDescending<Match> { it.automatic }.thenByDescending { it.score }
            .thenByDescending { quality[it.song.id] ?: 0 })
        return Ranking(matches.map { it.song }, matches.firstOrNull()?.takeIf { it.automatic }?.song)
    }

    /** 同曲、同专辑且时长接近时，可以省去按专辑补搜的请求。 */
    fun isConfidentAlbumMatch(
        candidate: OnlineLyricCandidate?,
        title: String,
        durationMs: Long,
        albumTitle: String,
    ): Boolean {
        if (candidate == null) return false
        val album = normalizeAlbum(albumTitle)
        val durationDiff = durationDifferenceMs(candidate.durationSec, durationMs)
        return album.isNotEmpty() && album == normalizeAlbum(candidate.album) &&
            normalizeTitle(title) == normalizeTitle(candidate.name) &&
            durationDiff != null && durationDiff <= DURATION_TOLERANCE_MS
    }

    // 保留 Live、年份等版本信息，避免把不同专辑归一成同一张。
    private fun normalizeAlbum(raw: String): String =
        toHalfWidth(raw).lowercase().filter { it.isLetterOrDigit() }

    /** 标题归一化：去空白/大小写/全半角标点/括号后缀/feat./噪音词。 */
    fun normalizeTitle(raw: String): String {
        var value = toHalfWidth(raw.trim()).lowercase()
        if (value.isEmpty()) return ""
        value = FEAT_SEGMENT.replace(value, " ")
        value = TITLE_QUOTES.replace(value, "")
        value = BRACKET_SEGMENT.replace(value, " ")
        value = LATIN_NOISE.replace(value, " ")
        value = CJK_NOISE.replace(value, " ")
        return value.filter { it.isLetterOrDigit() }
    }

    /** 时长维度得分：越接近越高，差太远扣分；任一时长未知时不计分。 */
    private fun durationDifferenceMs(candidateDurationSec: Int, durationMs: Long): Long? =
        if (candidateDurationSec <= 0 || durationMs <= 0L) null
        else abs(candidateDurationSec * 1000L - durationMs)

    private fun durationScore(diffMs: Long?): Double {
        if (diffMs == null) return 0.0
        return when {
            diffMs <= DURATION_TOLERANCE_MS -> 40.0
            else ->
                40.0 * (DURATION_MAX_MS - diffMs).toDouble() /
                    (DURATION_MAX_MS - DURATION_TOLERANCE_MS).toDouble()
        }
    }

    /** 字符相似度：长串用二元组 Dice 系数，单字串退化为字符集合 Jaccard。 */
    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a.length == 1 || b.length == 1) {
            val setA = a.toSet()
            val setB = b.toSet()
            val intersection = setA.count { it in setB }
            val union = (setA + setB).size
            return if (union == 0) 0.0 else intersection.toDouble() / union
        }
        val bigramsA = a.windowed(2).toSet()
        val bigramsB = b.windowed(2).toSet()
        val intersection = bigramsA.count { it in bigramsB }
        val total = bigramsA.size + bigramsB.size
        return if (total == 0) 0.0 else 2.0 * intersection / total
    }

    /** 全角 ASCII 可见字符转半角、全角空格转普通空格；CJK 原样保留。 */
    private fun toHalfWidth(value: String): String = buildString(value.length) {
        for (char in value) {
            when {
                char.code in 0xFF01..0xFF5E -> append((char.code - 0xFEE0).toChar())
                char == '\u3000' -> append(' ')
                else -> append(char)
            }
        }
    }
}
