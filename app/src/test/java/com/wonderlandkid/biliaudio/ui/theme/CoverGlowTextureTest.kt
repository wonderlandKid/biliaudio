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
    fun artworkKeepsLocalColorsAndBlendsTheirEdges() {
        val inputSize = 40
        val pixels = IntArray(inputSize * inputSize) { index ->
            val x = index % inputSize
            val y = index / inputSize
            when {
                x in 16..27 && y in 12..27 -> blue
                x in 12..31 && y in 8..31 -> gold
                else -> red
            }
        }
        val texture = softenedCoverPixels(pixels, inputSize)
        val size = inputSize / 2
        fun pixel(x: Int, y: Int) = texture[y * size + x]

        assertEquals(red, pixel(0, 0))
        assertEquals(blue, pixel(10, 10))
        assertTrue(pixel(6, 5) !in setOf(red, gold, blue))
        for (dark in listOf(false, true)) {
            val localBlue = coverGlowColor(pixel(10, 10), dark)
            val outerRed = coverGlowColor(pixel(0, 0), dark)
            assertTrue(hueDistance(blue, localBlue) < 10.0)
            assertTrue(hueDistance(outerRed, localBlue) > 90.0)
        }
    }

    @Test
    fun coverColorsStayDistinctWithReadablePlayerRolesAndLyrics() {
        for (dark in listOf(false, true)) {
            val redScheme = dynamicColorScheme(Color(red), dark, style = PaletteStyle.Fidelity)
            val orangeScheme = dynamicColorScheme(Color(orange), dark, style = PaletteStyle.Fidelity)
            assertTrue(hueDistance(redScheme.primary.toArgb(), orangeScheme.primary.toArgb()) > 15.0)

            for (scheme in listOf(redScheme, orangeScheme)) {
                assertTrue(contrast(scheme.primary, scheme.onPrimary) >= 4.5f)
                for (sample in listOf(red, orange, blue, gold, 0xff000000.toInt(), 0xffffffff.toInt())) {
                    val backdrop = Color(coverGlowColor(sample, dark))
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
