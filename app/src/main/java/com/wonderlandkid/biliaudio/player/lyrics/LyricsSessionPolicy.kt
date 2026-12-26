package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.data.lyrics.LyricsText
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.StoredLyrics

/** 自动在线匹配的纯查询计划：清洗后的曲名、查询顺序与现场版回退标题。 */
internal data class LyricsSearchPlan(
    val cleanedTitle: String,
    val live: Boolean,
    val artist: String,
    val albumTitle: String,
    val queries: List<Pair<String, String>>,
    val fallbackTitle: String,
)

internal fun LyricsTrackKey.buildSearchPlan(): LyricsSearchPlan {
    val cleanedTitle = LyricsText.cleanTitle(this.title).ifBlank { this.title.trim() }
    val rawTitle = this.title.trim()
    val live = isLive
    val artist = this.artist.trim().takeUnless { it == this.albumTitle }.orEmpty()
    val queryTitle = if (live && !LyricsMatcher.isLive(cleanedTitle)) "$cleanedTitle Live" else cleanedTitle
    val queries = linkedSetOf(queryTitle to artist, rawTitle to artist)
    if (albumTitle.isNotBlank()) queries.add(queryTitle to albumTitle)
    queries.add(queryTitle to "")
    return LyricsSearchPlan(
        cleanedTitle = cleanedTitle,
        live = live,
        artist = artist,
        albumTitle = albumTitle,
        queries = queries.toList(),
        fallbackTitle = if (live) LyricsMatcher.liveBaseTitle(cleanedTitle) else cleanedTitle,
    )
}

/** 空 UID 历史曲目的共享行只有用户资产（手动选择/本地导入/已关闭）才可复用。 */
internal fun isReusableLegacyStored(stored: StoredLyrics): Boolean =
    stored.isManual || stored.suppressed || stored.sourceType == LyricSourceType.LOCAL_FILE

/** 当前快照是否应优先在线：只有本地原文可切在线，自有偏好优先于仍然生效的旧共享偏好。 */
internal fun resolvePrefersOnline(
    stored: StoredLyrics?,
    legacyUid: String?,
    activeStoredUid: String?,
    ownPreference: Boolean?,
    preference: (String) -> Boolean?,
): Boolean {
    val local = stored?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
    val legacyPreference = legacyUid?.takeIf { activeStoredUid == it }?.let(preference)
    return local != null && (ownPreference ?: legacyPreference ?: false)
}

/** 现场版曲目读到自动匹配的录音室在线快照时需要重新匹配。 */
internal fun LyricsTrackKey.isOutdatedLiveStored(stored: StoredLyrics?): Boolean =
    isLive && stored?.sourceType == LyricSourceType.ONLINE &&
        !stored.isManual && !LyricsMatcher.isLive(stored.sourceName)

/** 同一份候选池优先显示已选版本，其次保留最匹配版本。 */
internal fun LyricsUiState.existingCandidateId(
    preferredCandidateId: () -> Long?,
): Long? = when {
    prefersOnline -> preferredCandidateId()
    sourceType == LyricSourceType.ONLINE -> selectedCandidateId
    else -> null
}

internal fun orderOnlineCandidates(
    selected: OnlineLyricCandidate?,
    matched: OnlineLyricCandidate?,
    merged: Collection<OnlineLyricCandidate>,
): List<OnlineLyricCandidate> =
    (listOfNotNull(selected, matched) + merged).distinctBy { it.rawLyrics.trim() }

internal fun ParsedLyrics.candidateQuality(): Int =
    (if (hasTranslation()) 2 else 0) + (if (lines.any { it is LyricItem.WordsLyric }) 1 else 0)

/** 来源面板/顶栏展示用的候选名称。 */
internal fun OnlineLyricCandidate.sourceLabel(): String =
    buildString {
        if (artist.isNotBlank()) append("$artist - ")
        append(name)
        if (!LyricsMatcher.isLive(name) && LyricsMatcher.isLive(album)) append(" · $album")
    }

private fun ParsedLyrics.hasTranslation() = lines.any { it.preferredTranslation() != null }

internal fun ParsedLyrics.formatLabel(): String {
    val timing = when {
        lines.any { it is LyricItem.WordsLyric } -> "逐字"
        isSynced -> "同步"
        else -> "文本"
    }
    return if (hasTranslation()) "双语 · $timing" else "原文 · $timing"
}

/** 手选、自动匹配和进程内复用只改变显示来源，不丢弃本地歌词与偏移。 */
internal fun LyricsUiState.withOnline(
    candidate: OnlineLyricCandidate,
    parsed: ParsedLyrics,
    manual: Boolean,
) = copy(
    isLoading = false,
    isSearching = false,
    parsed = parsed,
    rawText = candidate.rawLyrics,
    selectedCandidateId = candidate.id,
    sourceType = LyricSourceType.ONLINE,
    sourceName = candidate.sourceLabel(),
    isManual = manual,
    suppressed = false,
    searchError = null,
    errorMessage = null,
)

/** 搜索只刷新候选，不替换当前正在展示的原文。 */
internal fun LyricsUiState.withSearchResults(pool: CandidatePoolResult): LyricsUiState {
    val empty = pool.candidates.isEmpty()
    val failure = if (pool.failed && empty) "歌词搜索失败，请稍后重试" else null
    val selected = selectedCandidateId ?: if (sourceType == LyricSourceType.ONLINE)
        pool.candidates.firstOrNull { it.rawLyrics == rawText }?.id else null
    return copy(
        isLoading = false,
        isSearching = false,
        candidates = pool.candidates,
        candidateFormats = pool.formats,
        recommendedCandidateId = pool.matched?.id,
        selectedCandidateId = selected,
        searchError = failure,
        errorMessage = when {
            failure != null -> errorMessage ?: failure
            empty && parsed == null -> "暂无歌词"
            else -> errorMessage
        },
    )
}
