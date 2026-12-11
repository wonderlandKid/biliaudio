package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSeedTest {
    @Test
    fun nearGrayCoverWithSmallGreenLetteringStaysNeutral() {
        val pixels = IntArray(1_000) { index ->
            when {
                index < 20 -> 0xFF37A462.toInt()
                index < 500 -> 0xFF151718.toInt()
                index < 900 -> 0xFF80848A.toInt()
                else -> 0xFFEBE7E9.toInt()
            }
        }

        assertEquals(NEUTRAL_COVER_SEED, coverSeedFromPixels(pixels))
    }

    @Test
    fun adjacentShadesCanTogetherSupplyTheDominantHue() {
        val pixels = IntArray(1_000) { index ->
            when {
                index < 90 -> 0xFFE32036.toInt()
                index < 180 -> 0xFFB32227.toInt()
                index < 280 -> 0xFF2553CC.toInt()
                else -> 0xFF353535.toInt()
            }
        }
        val seed = Hct.fromInt(requireNotNull(coverSeedFromPixels(pixels)))
        val hueDifference = abs(seed.hue - Hct.fromInt(pixels.first()).hue)

        assertTrue(minOf(hueDifference, 360.0 - hueDifference) < 20.0)
        assertTrue(seed.chroma > 65.0)
    }

    @Test
    fun solidRedAndOrangeKeepTheirOriginalColorAsTheSeed() {
        for (argb in listOf(0xFFDB3F4A.toInt(), 0xFFE37C3A.toInt())) {
            assertEquals(argb, coverSeedFromPixels(IntArray(256) { argb }))
        }
    }

    @Test
    fun smallBridgeBetweenTwoHueClustersDoesNotBecomeTheSeed() {
        val red = Hct.from(15.0, 75.0, 48.0).toInt()
        val brown = Hct.from(35.0, 28.0, 42.0).toInt()
        val orange = Hct.from(58.0, 55.0, 58.0).toInt()
        val pixels = IntArray(1_000) { index ->
            when {
                index < 840 -> red
                index < 910 -> brown
                else -> orange
            }
        }

        assertEquals(red, coverSeedFromPixels(pixels))
    }

    @Test
    fun transparentPixelsDoNotCountTowardColorCoverage() {
        assertNull(coverSeedFromPixels(IntArray(16) { 0x0000FF00 }))
        val seed = coverSeedFromPixels(IntArray(256) { index ->
            if (index < 24) 0xFF0855E5.toInt() else 0x0000FF00
        })

        assertNotNull(seed)
        assertTrue(Hct.fromInt(requireNotNull(seed)).chroma > 20.0)
    }
}
