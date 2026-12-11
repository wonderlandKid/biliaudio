package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.hct.Hct
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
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
            val texture = coverGlowPixels(first, dark)
            assertArrayEquals(texture, coverGlowPixels(rearranged, dark))
            val left = texture[COVER_GLOW_SIZE * (COVER_GLOW_SIZE / 2)]
            val right = texture[COVER_GLOW_SIZE * (COVER_GLOW_SIZE / 2 + 1) - 1]
            assertTrue(hueDistance(left, blue) < 35)
            assertTrue(hueDistance(right, gold) < 35)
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
        assertEquals(CoverColors(orange), coverColorsFromPixels(artwork))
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
                for (pixel in coverGlowPixels(colors, dark)) {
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
}
