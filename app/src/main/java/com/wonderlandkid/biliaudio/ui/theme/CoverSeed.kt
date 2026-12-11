package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import kotlin.math.abs

internal val NEUTRAL_COVER_SEED = 0xFF777777.toInt()
private const val MIN_COLOR_COVERAGE = 0.15
private const val NEIGHBOR_HUE_DEGREES = 25.0

private data class CoverSwatch(val color: Hct, val population: Int)

internal fun coverSeedFromPixels(pixels: IntArray): Int? {
    val opaquePixels = pixels.filter { (it ushr 24) >= 200 }.toIntArray()
    if (opaquePixels.isEmpty()) return null

    val swatches = QuantizerCelebi.quantize(opaquePixels, maxColors = 24)
        .map { (argb, population) -> CoverSwatch(Hct.fromInt(argb), population) }
        .filter { it.color.chroma >= 18.0 && it.color.tone in 14.0..94.0 }

    // 用同色系的总面积选组，再取组内面积最大的原色，避免小色块因处在色相交界而变成种子。
    val dominantGroup = swatches
        .map { candidate -> swatches.filter { candidate.isNearHue(it) } }
        .maxByOrNull { group -> group.sumOf(CoverSwatch::population) }
        ?: return NEUTRAL_COVER_SEED
    if (dominantGroup.sumOf(CoverSwatch::population) < opaquePixels.size * MIN_COLOR_COVERAGE) {
        return NEUTRAL_COVER_SEED
    }
    return dominantGroup.maxBy(CoverSwatch::population).color.toInt()
}

private fun CoverSwatch.isNearHue(other: CoverSwatch): Boolean {
    val delta = abs(color.hue - other.color.hue)
    return minOf(delta, 360.0 - delta) <= NEIGHBOR_HUE_DEGREES
}
