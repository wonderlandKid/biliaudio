package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.hct.Hct
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverGlowTextureTest {
    private val red = 0xffdb3f4a.toInt()
    private val orange = 0xffe37c3a.toInt()
    private val blue = 0xff2677ad.toInt()
    private val gold = 0xffe7b547.toInt()

    @Test
    fun backgroundRetainsCoherentAccentsWithoutCarryingArtworkPositions() {
        val artwork = IntArray(1_000) { index ->
            when {
                index < 70 -> blue
                index < 120 -> gold
                else -> red
            }
        }
        val first = requireNotNull(coverColorsFromPixels(artwork))
        val rearranged = requireNotNull(coverColorsFromPixels(artwork.reversedArray()))

        assertEquals(red, first.seed)
        assertEquals(listOf(blue, gold), first.accents)
        for (dark in listOf(false, true)) {
            val palette = coverGlowPalette(first.copy(coverage = emptyList()), dark)
            assertEquals(palette, coverGlowPalette(rearranged.copy(coverage = emptyList()), dark))
            assertEquals(coverGlowPalette(first, dark), coverGlowPalette(rearranged, dark))
            assertTrue(hueDistance(palette.fields[0], blue) < 15.0)
            assertTrue(hueDistance(palette.fields[1], gold) < 15.0)
        }
    }

    @Test
    fun singleColorArtworkIgnoresCornerLabelColors() {
        val artwork = IntArray(1_000) { index ->
            when {
                index < 3 -> blue
                index < 20 -> 0xff000000.toInt()
                index < 40 -> 0xffffffff.toInt()
                else -> orange
            }
        }
        val colors = requireNotNull(coverColorsFromPixels(artwork))
        assertEquals(orange, colors.seed)
        assertTrue(colors.accents.isEmpty())
    }

    @Test
    fun monochromeArtworkUsesItsLightAndDarkRange() {
        val cover = IntArray(100) { if (it < 50) 0xff111111.toInt() else 0xffcccccc.toInt() }
        val colors = requireNotNull(coverColorsFromPixels(cover))
        assertEquals(NEUTRAL_COVER_SEED, colors.seed)
        assertTrue(colors.accents.isEmpty())
        val tones = coverGlowPalette(colors, false).fields.map { Hct.fromInt(it).tone }
        assertTrue(tones.max() - tones.min() > 9.0)
        val muted = listOf(0xff707070.toInt(), 0xff909090.toInt())
        for (dark in listOf(false, true)) {
            val mesh = meshColors(muted, dark).map(Hct::fromInt)
            assertTrue(mesh.last().tone - mesh.first().tone > 4.0)
            assertTrue(mesh.all { it.chroma < 5.0 })
        }
    }

    @Test
    fun backgroundsKeepPlayerRolesAndLyricsReadable() {
        val sampleColors = listOf(CoverColors(red, listOf(blue, gold)), CoverColors(orange))
        for (dark in listOf(false, true)) {
            val redScheme = dynamicColorScheme(Color(red), dark, style = PaletteStyle.Fidelity)
            val orangeScheme = dynamicColorScheme(Color(orange), dark, style = PaletteStyle.Fidelity)
            assertTrue(hueDistance(redScheme.primary.toArgb(), orangeScheme.primary.toArgb()) > 15.0)

            for ((colors, scheme) in sampleColors.zip(listOf(redScheme, orangeScheme))) {
                assertTrue(contrast(scheme.primary, scheme.onPrimary) >= 4.5f)
                val palette = coverGlowPalette(colors, dark)
                for (pixel in palette.fields + palette.base) {
                    val backdrop = Color(pixel)
                    val inactive = scheme.onSurface.copy(alpha = 0.8f).compositeOver(backdrop)
                    assertTrue(contrast(inactive, backdrop) >= 4.5f)
                    assertTrue(contrast(scheme.onSurfaceVariant, backdrop) >= 4.5f)
                    assertTrue(contrast(scheme.primary, backdrop) >= 3f)
                }
            }
        }
    }

    private fun hueDistance(a: Int, b: Int): Double {
        val delta = abs(Hct.fromInt(a).hue - Hct.fromInt(b).hue)
        return minOf(delta, 360.0 - delta)
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    @Test
    fun meshPreservesSpatialOrderAndBoundsTones() {
        val pixels = IntArray(400) { if (it % 20 < 10) red else blue }
        val grid = sampleGlowGrid(pixels, 20, orange)
        assertEquals(red, grid.first())
        assertEquals(blue, grid.last())
        assertEquals(grid.reversed(), sampleGlowGrid(pixels.reversedArray(), 20, orange))
        for (dark in listOf(true, false)) {
            val range = if (dark) 12.0..26.0 else 84.0..98.0
            assertTrue(meshColors(grid, dark).all { Hct.fromInt(it).tone in range })
        }
    }

    @Test
    fun transparentCellsUseFallbackAndSmallAccentRetainsCoverage() {
        assertTrue(sampleGlowGrid(IntArray(400), 20, red).all { it == red })
        val colors = requireNotNull(coverColorsFromPixels(IntArray(1000) { if (it < 10) blue else red }))
        assertEquals(0.01, colors.coverage.single(), 0.00001)
    }

    @Test
    fun coverageWeightsEachAccentAgainstItsOwnFallback() {
        val colors = CoverColors(red, listOf(blue, gold))
        for (dark in listOf(false, true)) {
            val raw = coverGlowPalette(colors, dark)
            val fallback = coverGlowPalette(CoverColors(red), dark)
            val mixed = coverGlowPalette(colors.copy(coverage = listOf(0.0065, 0.08)), dark)
            assertEquals(fallback.fields[0], mixed.fields[0])
            assertEquals(raw.fields[1], mixed.fields[1])
            assertEquals(fallback.fields[2], mixed.fields[2])
            val half = coverGlowPalette(colors.copy(coverage = listOf(0.04325)), dark)
            for (shift in listOf(0, 8, 16, 24)) {
                fun component(palette: CoverGlowPalette) = (palette.fields.first() ushr shift) and 255
                assertEquals((component(raw) + component(fallback)) / 2, component(half))
            }
        }
    }
}
