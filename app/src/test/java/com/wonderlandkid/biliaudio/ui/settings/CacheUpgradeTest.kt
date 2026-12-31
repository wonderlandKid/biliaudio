package com.wonderlandkid.biliaudio.ui.settings

import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.AudioOffer
import com.wonderlandkid.biliaudio.data.repository.CachedAudio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CacheUpgradeTest {
    @Test fun onlyUniqueCachedPagesWithLosslessSourcesArePlanned() = runBlocking {
        val album = Album(id = 1, bvid = "BV1", cid = 9, title = "A", artist = "B", coverUrl = "", durationMs = 3000)
        fun entry(cid: Long, quality: Int = 30280) = album to
            CachedAudio(1, album.bvid, cid, cid.toInt(), "file", quality, "", 16, 0)
        val probes = mutableListOf<Long>()
        val plan = planUpgrade(listOf(entry(1), entry(1), entry(2, HI_RES_AUDIO_ID),
            entry(3, STANDARD_FLAC_ID), entry(4), entry(5))) {
            probes += it.cid
            when (it.cid) {
                1L -> AudioOffer(true, hiResBytes = 250)
                4L -> AudioOffer(false)
                else -> null
            }
        }
        assertEquals(listOf(1L, 4L, 5L), probes)
        assertEquals(listOf(1L, 2L), plan.pages.map { it.album.cid })
        assertEquals(listOf(250L, 0L), plan.pages.map { it.download })
        assertEquals(listOf(1, 1, 1), listOf(plan.standard, plan.unavailable, plan.unknown))
    }

    @Test fun resumeOnlyUnchangedSelectedPagesWithoutProbing() = runBlocking {
        val album = Album(id = 1, bvid = "BV1", cid = 9, title = "A", artist = "B", coverUrl = "", durationMs = 3000)
        fun audio(id: Long) = CachedAudio(1, album.bvid, id, 1, "file", 30280, "", 16, 10)
        val selected = (1L..6L).map { audio(it).upgradeKey(album.id) }.toSet()
        val entries = listOf(audio(1), audio(2).copy(audioQualityId = STANDARD_FLAC_ID),
            audio(3).copy(cachedAtMs = 11), audio(4).copy(bytes = 17), audio(7)).map { album to it } +
            (album.copy(id = 2) to audio(5))
        val plan = planUpgrade(entries, selected) { error("恢复预览不联网") }
        assertEquals(listOf(audio(1)), plan.pages.map { it.original })
        assertEquals(null, plan.pages.single().download)
    }

    @Test fun stageTimeIgnoresPreviousDownloadAndLongSuspension() {
        val timer = com.wonderlandkid.biliaudio.ui.CacheStageTimer()
        val progress = com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress(1, 2, 0, 100)
        assertEquals(null, timer.remainingSeconds(progress, 0))
        assertEquals(8L, timer.remainingSeconds(progress.copy(completed = 20), 2000))
        val conversion = progress.copy(converting = true, completed = 30)
        assertEquals(null, timer.remainingSeconds(conversion, 3000))
        assertEquals(6L, timer.remainingSeconds(conversion.copy(completed = 40), 4000))
        assertEquals(null, timer.remainingSeconds(conversion.copy(completed = 50), 45000))
        assertEquals(null, timer.remainingSeconds(conversion.copy(pageIndex = 2, completed = 60), 47000))
    }
}
