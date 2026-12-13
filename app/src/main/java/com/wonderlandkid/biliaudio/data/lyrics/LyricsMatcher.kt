package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate

/** 在线歌词候选自动匹配：标题归一化 + 标题得分 + 时长得分，低于阈值返回 null；评分细节见 docs/LYRICS.md。 */
object LyricsMatcher {

    /** 匹配总分门槛；低于该分数视为没有可信候选。 */
    private const val THRESHOLD = 70.0

    private const val SCORE_TITLE_EXACT = 100.0
    private const val SCORE_CONTAINS_BASE = 50.0
    private const val SCORE_CONTAINS_RATIO = 40.0
    private const val SCORE_SIMILARITY_MAX = 55.0

    private const val DURATION_TOLERANCE_MS = 3_000L
    private const val DURATION_MAX_MS = 20_000L
    private const val SCORE_DURATION_CLOSE = 40.0
    private const val SCORE_ALBUM_EXACT = 15.0

    /** 包住整个歌名的引号/书名号：只去壳、保留内容（`《晴天》` → `晴天`）。 */
    private val TITLE_QUOTES = Regex("""[《》「」『』“”‘’]""")

    private val remix = Regex("""\bremix\b|混音版""", RegexOption.IGNORE_CASE)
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

    /**
     * 从在线候选里挑出最匹配的一首。
     *
     * @param candidates 歌词 API 返回的多来源候选
     * @param title 曲名（建议先 [LyricsText.cleanTitle]；这里仍会再归一化一次）
     * @param durationMs 曲目时长（毫秒），≤0 表示未知（此时忽略时长维度）
     * @return 最佳候选；没有可信匹配时返回 null
     */
    fun bestMatch(
        candidates: List<OnlineLyricCandidate>,
        title: String,
        durationMs: Long,
        live: Boolean = isLive(title),
        albumTitle: String = "",
        artist: String = "",
        quality: Map<Long, Int> = emptyMap(),
    ): OnlineLyricCandidate? {
        if (candidates.isEmpty()) return null
        val normalizedTitle = normalizeTitle(title)
        if (normalizedTitle.isEmpty()) return null

        val normalizedAlbum = normalizeAlbum(albumTitle)
        val singer = normalizeAlbum(artist)
        var best: OnlineLyricCandidate? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (candidate in candidates) {
            if (candidate.rawLyrics.isBlank()) continue
            val normalizedName = normalizeTitle(candidate.name)
            if (normalizedName.isEmpty()) continue
            val titlePart = titleScore(normalizedTitle, normalizedName)
            val candidateLive = isLive(candidate.name) || isLive(candidate.album)
            if (candidateLive != live) continue
            val durationDiff = durationDifferenceMs(candidate.durationSec, durationMs)
            if (durationDiff != null && durationDiff > DURATION_MAX_MS) continue
            var score = titlePart + durationScore(durationDiff)
            if (titlePart == SCORE_TITLE_EXACT) {
                if (normalizedAlbum.isNotEmpty() && normalizedAlbum == normalizeAlbum(candidate.album) &&
                    (durationDiff == null || durationDiff <= DURATION_TOLERANCE_MS)
                ) {
                    score += SCORE_ALBUM_EXACT
                }
                if (live && durationDiff != null) score -= durationDiff / 10_000.0
            }
            if (score < THRESHOLD) continue
            if (singer.isNotEmpty() && normalizeAlbum(candidate.artist) == singer) score += 24
            if (remix.containsMatchIn(title) != remix.containsMatchIn(candidate.name)) continue
            if (score > bestScore || (score == bestScore &&
                    (quality[candidate.id] ?: 0) > (quality[best?.id] ?: 0))) {
                bestScore = score
                best = candidate
            }
        }
        return best?.takeIf { bestScore >= THRESHOLD }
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

    /** 标题维度得分：完全相等 > 包含 > 相似度。 */
    private fun titleScore(title: String, candidate: String): Double {
        if (title == candidate) return SCORE_TITLE_EXACT

        // 包含关系仅对 ≥2 字标题生效：单字曲名（如「爱」）包含在长标题里太容易误判，
        // 交给相似度打分兜底（通常不足以越过阈值）
        val shorterText = if (title.length <= candidate.length) title else candidate
        val longerText = if (title.length <= candidate.length) candidate else title
        if (shorterText.length >= 2 && longerText.contains(shorterText)) {
            val shorter = shorterText.length.toDouble()
            val longer = longerText.length.toDouble()
            return SCORE_CONTAINS_BASE + SCORE_CONTAINS_RATIO * (shorter / longer)
        }

        return SCORE_SIMILARITY_MAX * similarity(title, candidate)
    }

    /** 时长维度得分：越接近越高，差太远扣分；任一时长未知时不计分。 */
    private fun durationDifferenceMs(candidateDurationSec: Int, durationMs: Long): Long? =
        if (candidateDurationSec <= 0 || durationMs <= 0L) null
        else kotlin.math.abs(candidateDurationSec * 1000L - durationMs)

    private fun durationScore(diffMs: Long?): Double {
        if (diffMs == null) return 0.0
        return when {
            diffMs <= DURATION_TOLERANCE_MS -> SCORE_DURATION_CLOSE
            else ->
                SCORE_DURATION_CLOSE * (DURATION_MAX_MS - diffMs).toDouble() /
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
