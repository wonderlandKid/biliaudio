package com.wonderlandkid.biliaudio.player.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSessionPolicyTest {

    @Test
    fun searchPlan_buildsOrderedQueriesAndCleanedTitle() {
        val plan = key(
            title = "专辑_01_晴天",
            artist = "周杰伦",
            albumTitle = "叶惠美",
        ).buildSearchPlan()

        assertEquals("晴天", plan.cleanedTitle)
        assertEquals("周杰伦", plan.artist)
        assertEquals("叶惠美", plan.albumTitle)
        assertFalse(plan.live)
        assertEquals("晴天", plan.fallbackTitle)
        assertEquals(
            listOf(
                "晴天" to "周杰伦",
                "专辑_01_晴天" to "周杰伦",
                "晴天" to "叶惠美",
                "晴天" to "",
            ),
            plan.queries,
        )
    }

    @Test
    fun searchPlan_albumAsArtistDedupesQueriesAndKeepsLiveFallback() {
        val plan = key(
            title = "晴天",
            artist = "现场专辑",
            albumTitle = "现场专辑",
        ).buildSearchPlan()

        assertTrue(plan.live)
        assertEquals("晴天", plan.cleanedTitle)
        assertEquals("", plan.artist)
        assertEquals("现场专辑", plan.albumTitle)
        assertEquals("晴天", plan.fallbackTitle)
        assertEquals(
            listOf(
                "晴天 Live" to "",
                "晴天" to "",
                "晴天 Live" to "现场专辑",
            ),
            plan.queries,
        )
    }

    @Test
    fun legacyStored_isReusableOnlyForManualSuppressedOrLocal() {
        assertFalse(isReusableLegacyStored(stored(LyricSourceType.ONLINE)))
        assertTrue(isReusableLegacyStored(stored(LyricSourceType.ONLINE, isManual = true)))
        assertTrue(isReusableLegacyStored(stored(LyricSourceType.ONLINE, suppressed = true)))
        assertTrue(isReusableLegacyStored(stored(LyricSourceType.LOCAL_FILE)))
        assertFalse(isReusableLegacyStored(stored(LyricSourceType.NONE)))
    }

    @Test
    fun prefersOnline_requiresLocalAndUsesOwnThenActiveLegacyPreference() {
        val local = stored(LyricSourceType.LOCAL_FILE)
        val online = stored(LyricSourceType.ONLINE)
        var legacyCalls = 0
        val preference: (String) -> Boolean? = { uid ->
            legacyCalls++
            if (uid == "legacy") true else null
        }

        assertTrue(
            resolvePrefersOnline(
                stored = local,
                legacyUid = "legacy",
                activeStoredUid = "legacy",
                ownPreference = null,
                preference = preference,
            ),
        )
        assertTrue(
            resolvePrefersOnline(
                stored = local,
                legacyUid = "legacy",
                activeStoredUid = "legacy",
                ownPreference = true,
                preference = preference,
            ),
        )
        assertFalse(
            resolvePrefersOnline(
                stored = local,
                legacyUid = "legacy",
                activeStoredUid = "legacy",
                ownPreference = false,
                preference = preference,
            ),
        )
        assertFalse(
            resolvePrefersOnline(
                stored = online,
                legacyUid = "legacy",
                activeStoredUid = "legacy",
                ownPreference = true,
                preference = preference,
            ),
        )
        assertEquals(4, legacyCalls)

        legacyCalls = 0
        assertFalse(
            resolvePrefersOnline(
                stored = local,
                legacyUid = "legacy",
                activeStoredUid = "own",
                ownPreference = null,
                preference = preference,
            ),
        )
        assertEquals(0, legacyCalls)
    }

    @Test
    fun outdatedLiveStored_onlyAppliesToAutoOnlineNonLiveSource() {
        val liveKey = key(title = "晴天", albumTitle = "演唱会现场")
        val autoOnline = stored(LyricSourceType.ONLINE).copy(sourceName = "录音室版")

        assertTrue(liveKey.isOutdatedLiveStored(autoOnline))
        assertFalse(liveKey.isOutdatedLiveStored(autoOnline.copy(isManual = true)))
        assertFalse(liveKey.isOutdatedLiveStored(autoOnline.copy(sourceName = "现场版")))
        assertFalse(liveKey.isOutdatedLiveStored(stored(LyricSourceType.LOCAL_FILE)))
        assertFalse(key(title = "晴天", albumTitle = "叶惠美").isOutdatedLiveStored(autoOnline))
        assertFalse(liveKey.isOutdatedLiveStored(null))
    }

    @Test
    fun candidateSelection_andOrderingKeepExistingPriority() {
        val a = candidate(1, "[00:01]A")
        val b = candidate(2, "[00:01]B")
        val merged = linkedMapOf(1L to a, 2L to b)
        var preferredCalls = 0
        val preferred: () -> Long? = {
            preferredCalls++
            1L
        }

        assertNull(
            LyricsUiState(
                sourceType = LyricSourceType.LOCAL_FILE,
                selectedCandidateId = 2L,
            ).selectExistingCandidate(merged, preferred),
        )
        assertEquals(0, preferredCalls)
        assertEquals(
            a,
            LyricsUiState(prefersOnline = true).selectExistingCandidate(merged, preferred),
        )
        assertEquals(1, preferredCalls)
        assertEquals(
            b,
            LyricsUiState(
                sourceType = LyricSourceType.ONLINE,
                selectedCandidateId = 2L,
            ).selectExistingCandidate(merged, preferred),
        )
        assertEquals(1, preferredCalls)

        val duplicateA = a.copy(id = 3L, rawLyrics = " [00:01]A ")
        assertEquals(
            listOf(1L, 2L),
            orderOnlineCandidates(a, b, listOf(duplicateA, b)).map { it.id },
        )
    }

    @Test
    fun sourceAndFormatLabels_stayStable() {
        assertEquals("歌手 - 歌名", candidate(1, "[00:01]A").sourceLabel())
        assertEquals(
            "歌手 - 歌名 · 现场专辑",
            candidate(1, "[00:01]A").copy(album = "现场专辑").sourceLabel(),
        )

        val plain = ParsedLyrics(
            lines = listOf(LyricItem.NormalLyric(content = "A", time = 0L, key = "l0")),
            isSynced = false,
        )
        assertEquals("原文 · 文本", plain.formatLabel())

        val translated = ParsedLyrics(
            lines = listOf(
                LyricItem.NormalLyric(
                    content = "A",
                    translation = "译文",
                    time = 0L,
                    key = "l1",
                ),
            ),
            isSynced = true,
        )
        assertEquals("双语 · 同步", translated.formatLabel())

        val words = ParsedLyrics(
            lines = listOf(
                LyricItem.WordsLyric(
                    words = emptyList(),
                    translation = emptyList(),
                    startTime = 0L,
                    endTime = 1_000L,
                    key = "w1",
                ),
            ),
            isSynced = true,
        )
        assertEquals("原文 · 逐字", words.formatLabel())
    }

    private fun key(
        title: String,
        artist: String = "歌手",
        albumTitle: String = "专辑",
        durationMs: Long = 180_000L,
    ) = LyricsTrackKey(
        uid = "uid-1",
        legacyUid = null,
        trackId = 1L,
        startMs = 0L,
        title = title,
        artist = artist,
        albumTitle = albumTitle,
        durationMs = durationMs,
    )

    private fun stored(
        sourceType: LyricSourceType,
        isManual: Boolean = false,
        suppressed: Boolean = false,
    ) = StoredLyrics(
        trackUid = "album:1",
        rawLyrics = "[00:01]行",
        sourceType = sourceType,
        sourceName = "来源",
        isManual = isManual,
        suppressed = suppressed,
    )

    private fun candidate(id: Long, raw: String) = OnlineLyricCandidate(
        id = id,
        name = "歌名",
        artist = "歌手",
        durationSec = 180,
        rawLyrics = raw,
    )
}
