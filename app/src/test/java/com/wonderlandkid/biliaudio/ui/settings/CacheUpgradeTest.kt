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
}
