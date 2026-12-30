package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.data.lyrics.LyricsParser
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 每轮查询独享候选池。仅在 IO 调度器运行，不读写当前播放会话。 */
internal class LyricsSearch(private val repository: LyricsRepository, key: LyricsTrackKey) {
    private val plan = key.buildSearchPlan()
    private val duration = key.durationMs
    private val candidates = linkedMapOf<Long, OnlineLyricCandidate>()
    private val formats = mutableMapOf<Long, String>()
    private val quality = mutableMapOf<Long, Int>()
    private var failed = false
    private var ranking = LyricsMatcher.Ranking(emptyList(), null)

    suspend fun run(selectedId: Long?): CandidatePoolResult {
        for ((query, hint) in plan.queries) {
            collect { repository.searchOnline(query, hint) }
            val match = ranking.best ?: continue
            val confident = match.artist.equals(plan.artist, true) || albumMatches()
            if (confident && (quality.getValue(match.id) >= 2 || hint == plan.albumTitle)) break
        }
        val album = plan.albumTitle.trim()
        val title = plan.fallbackTitle
        if (title.isNotBlank() && album.isNotEmpty() && !albumMatches()) {
            collect { repository.searchLrclib(title, album, plan.live) }
        }
        if (plan.live && ranking.best == null && title.isNotBlank()) {
            collect { repository.searchLrclib(title, album = "", live = true) }
        }
        val ordered = orderOnlineCandidates(candidates[selectedId], ranking.best, ranking.candidates)
        return CandidatePoolResult(ordered, ranking.best, failed, formats)
    }

    private fun albumMatches() =
        LyricsMatcher.isConfidentAlbumMatch(ranking.best, plan.cleanedTitle, duration, plan.albumTitle.trim())

    private suspend fun collect(request: suspend () -> List<OnlineLyricCandidate>) {
        currentCoroutineContext().ensureActive()
        val results = try {
            request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failed = true
            Diag.log("Lyrics", "candidate lookup failed: ${error.javaClass.simpleName}")
            return
        }
        for (candidate in results) {
            currentCoroutineContext().ensureActive()
            if (candidate.id in candidates) continue
            val parsed = LyricsParser.parse(candidate.rawLyrics)
            if (parsed.isEmpty) continue
            candidates[candidate.id] = candidate
            formats[candidate.id] = parsed.formatLabel()
            quality[candidate.id] = parsed.candidateQuality()
        }
        ranking = LyricsMatcher.rank(
            candidates.values, plan.cleanedTitle, duration, plan.live, plan.albumTitle, plan.artist, quality,
        )
    }
}

internal data class CandidatePoolResult(
    val candidates: List<OnlineLyricCandidate>,
    val matched: OnlineLyricCandidate?,
    val failed: Boolean,
    val formats: Map<Long, String>,
)
