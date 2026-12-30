package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMatcherTest {

    private fun candidate(
        id: Long,
        name: String,
        durationSec: Int,
        artist: String = "某歌手",
    ) = OnlineLyricCandidate(
        id = id,
        name = name,
        artist = artist,
        durationSec = durationSec,
        rawLyrics = "[00:01.00]$name",
    )

    @Test
    fun bestMatch_prefersExactTitleOverContainment() {
        val exact = candidate(1, "晴天", 269)
        val longer = candidate(2, "晴天娃娃", 269)

        val matched = LyricsMatcher.rank(listOf(longer, exact), "晴天", 269_000).best

        assertSame(exact, matched)
    }

    @Test
    fun bestMatch_returnsNullWhenNoCandidateTitleMatches() {
        val unrelated = candidate(1, "七里香", 269)

        assertNull(LyricsMatcher.rank(listOf(unrelated), "晴天", 269_000).best)
    }

    @Test
    fun bestMatch_returnsNullForEmptyCandidatesOrTitle() {
        assertNull(LyricsMatcher.rank(emptyList(), "晴天", 269_000).best)
        assertNull(LyricsMatcher.rank(listOf(candidate(1, "晴天", 269)), "   ", 269_000).best)
    }

    @Test
    fun bestMatch_usesDurationToChooseBetweenSameTitleCandidates() {
        val rightLength = candidate(1, "起风了", 326)
        val wrongLength = candidate(2, "起风了", 200)

        val matched = LyricsMatcher.rank(listOf(wrongLength, rightLength), "起风了", 326_000).best

        assertSame(rightLength, matched)
    }

    @Test
    fun bestMatch_prefersSameAlbumForSameTitleAndSimilarDuration() {
        val otherAlbum = candidate(1, "晴天", 269).copy(album = "精选合集")
        val sameAlbum = candidate(2, "晴天", 271).copy(album = "葉惠美")

        val matched = LyricsMatcher.rank(listOf(otherAlbum, sameAlbum), "晴天", 269_000, albumTitle = "《葉惠美》").best

        assertSame(sameAlbum, matched)
    }

    @Test
    fun bestMatch_doesNotFavorSameAlbumWithDifferentTimingOrEmptyLyrics() {
        val closeVersion = candidate(1, "晴天", 269).copy(album = "精选合集")
        val longVersion = candidate(2, "晴天", 320).copy(album = "葉惠美")
        val emptyLyrics = candidate(3, "晴天", 269).copy(album = "葉惠美", rawLyrics = "")

        val matched = LyricsMatcher.rank(
            listOf(longVersion, emptyLyrics, closeVersion), "晴天", 269_000, albumTitle = "葉惠美",
        ).best

        assertSame(closeVersion, matched)
    }

    @Test
    fun albumConfidence_requiresSameTitleVersionAndKnownCloseDuration() {
        val exact = candidate(1, "Come Together", 259).copy(album = "Abbey Road")

        assertTrue(LyricsMatcher.isConfidentAlbumMatch(exact, "Come Together", 260_000, "Abbey Road"))
        assertFalse(LyricsMatcher.isConfidentAlbumMatch(exact, "Come Together", 260_000, "Abbey Road (Live)"))
        assertFalse(LyricsMatcher.isConfidentAlbumMatch(exact, "Come Together Now", 260_000, "Abbey Road"))
        assertFalse(LyricsMatcher.isConfidentAlbumMatch(exact, "Come Together", 280_000, "Abbey Road"))
        assertFalse(LyricsMatcher.isConfidentAlbumMatch(exact, "Come Together", 0, "Abbey Road"))
    }

    @Test
    fun bestMatch_rejectsDistantTimingAndUsesArtistBeforeTranslation() {
        val original = candidate(1, "Time", 413, "Pink Floyd")
        val cover = original.copy(id = 2, artist = "另一位歌手")
        val bilingual = original.copy(id = 3)
        assertNull(LyricsMatcher.rank(listOf(original), "Time", 180_000).best)
        assertSame(bilingual, LyricsMatcher.rank(
            listOf(cover, original, bilingual), "Time", 413_000,
            artist = "Pink Floyd", quality = mapOf(2L to 3, 3L to 2),
        ).best)
    }

    @Test
    fun bestMatch_matchesExactTitleWhenDurationUnknown() {
        val exact = candidate(1, "晴天", 0)

        // durationMs = 0（曲目时长未知）时不参与扣分，曲名完全一致即可匹配
        assertSame(exact, LyricsMatcher.rank(listOf(exact), "晴天", 0L).best)
    }

    @Test
    fun bestMatch_acceptsCandidateNameWithExtraWords() {
        val withArtistSuffix = candidate(1, "起风了 吴青峰", 326, "吴青峰")

        val matched = LyricsMatcher.rank(listOf(withArtistSuffix), "起风了", 326_000).best

        assertEquals(withArtistSuffix, matched)
    }

    @Test
    fun bestMatch_rejectsVeryShortTitleAgainstUnrelatedLongerTitle() {
        // 单字曲名「爱」不能因为包含关系匹配到「爱你一万年」
        val longer = candidate(1, "爱你一万年", 200)

        assertNull(LyricsMatcher.rank(listOf(longer), "爱", 200_000).best)
    }

    @Test
    fun bestMatch_usesLiveMetadataAndRejectsStudioTiming() {
        val studio = candidate(1, "晴天", 269)
        val distant = candidate(2, "晴天（现场版）", 315)
        val live = candidate(3, "晴天", 270).copy(album = "台北演唱会")
        assertNull(LyricsMatcher.rank(listOf(studio, distant), "晴天（Live）", 269_000).best)
        assertSame(live, LyricsMatcher.rank(listOf(studio, distant, live), "晴天（Live）", 269_000).best)
        assertSame(studio, LyricsMatcher.rank(listOf(live, studio), "晴天", 269_000).best)
    }

    @Test fun onlyCompatibleVersionsCanBeSelectedAutomatically() {
        val original = candidate(1, "认识你 (hidden track)", 331, "方大同").copy(album = "Soulboy")
        val live = original.copy(id = 2, name = "认识你 (Live)", durationSec = 245)
        val other = original.copy(id = 3, name = "因为你")
        val wrongArtist = original.copy(id = 4, artist = "其他", album = "其他")
        fun rank(vararg songs: OnlineLyricCandidate) =
            LyricsMatcher.rank(songs.toList(), "认识你", 331_000, albumTitle = "Soulboy", artist = "方大同")
        assertEquals(listOf(original, live), rank(other, live, original).candidates)
        assertNull(rank(wrongArtist, original.copy(name = "很高兴认识你")).best)
        assertNull(rank(wrongArtist.copy(album = "")).best)
        assertNull(rank(wrongArtist.copy(album = "Soulboy", durationSec = 340)).best)
        assertSame(original, rank(original).best)
        assertEquals(1L, rank(original.copy(artist = "方大同 / 嘉宾", album = "其他")).best?.id)
        assertEquals(1L, rank(original.copy(artist = "Khalil Fong")).best?.id)
        for (suffix in listOf("Acoustic", "Instrumental", "Demo", "Radio Edit", "Remix", "伴奏")) {
            assertNull(rank(original.copy(name = "认识你 ($suffix)")).best)
        }
        assertNull(LyricsMatcher.rank(listOf(original.copy(name = "曲名 (Part 2)")), "曲名 (Part 1)", 331000).best)
    }

    @Test
    fun normalizeTitle_stripsNoiseBracketsFeatAndPunctuation() {
        assertEquals("晴天", LyricsMatcher.normalizeTitle("晴天 (Live)"))
        assertEquals("晴天", LyricsMatcher.normalizeTitle("晴天【伴奏】"))
        assertEquals("晴天", LyricsMatcher.normalizeTitle("晴天 feat. 周杰伦"))
        assertEquals("晴天", LyricsMatcher.normalizeTitle("《晴天》"))
        assertEquals("abc", LyricsMatcher.normalizeTitle("Ａ Ｂ Ｃ"))
        assertEquals("", LyricsMatcher.normalizeTitle("   "))
    }
}
