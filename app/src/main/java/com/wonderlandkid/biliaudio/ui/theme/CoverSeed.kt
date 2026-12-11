package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import kotlin.math.abs

internal val NEUTRAL_COVER_SEED = 0xFF777777.toInt()
private const val MIN_COLOR_COVERAGE = 0.15
private const val NEIGHBOR_HUE_DEGREES = 25.0
private const val MIN_ACCENT_COVERAGE = 0.0065
private const val MIN_ACCENT_HUE_DISTANCE = 35.0

internal data class CoverColors(val seed: Int, val accents: List<Int> = emptyList())

private data class CoverSwatch(val color: Hct, val population: Int)

internal fun coverColorsFromPixels(pixels: IntArray): CoverColors? {
    val opaquePixels = pixels.filter { (it ushr 24) >= 200 }.toIntArray()
    if (opaquePixels.isEmpty()) return null

    val swatches = QuantizerCelebi.quantize(opaquePixels, maxColors = 24)
        .map { (argb, population) -> CoverSwatch(Hct.fromInt(argb), population) }
        .filter { it.color.chroma >= 18.0 && it.color.tone in 14.0..94.0 }

    // 用同色系的总面积选组，再取组内面积最大的原色，避免小色块因处在色相交界而变成种子。
    val dominantGroup = swatches
        .map { candidate -> swatches.filter { candidate.isNearHue(it) } }
        .maxByOrNull { group -> group.sumOf(CoverSwatch::population) }
        ?: return CoverColors(NEUTRAL_COVER_SEED)
    if (dominantGroup.sumOf(CoverSwatch::population) < opaquePixels.size * MIN_COLOR_COVERAGE) {
        return CoverColors(NEUTRAL_COVER_SEED)
    }
    val seed = dominantGroup.maxBy(CoverSwatch::population).color
    val accents = ArrayList<Hct>(2)
    val minPopulation = opaquePixels.size * MIN_ACCENT_COVERAGE
    val candidates = swatches
        .filter { it.population >= minPopulation && it.color.chroma >= 23.0 && it.color.tone in 39.0..93.0 }
        .sortedByDescending(CoverSwatch::population)
    for (swatch in candidates) {
        val color = swatch.color
        if (hueDistance(color, seed) < MIN_ACCENT_HUE_DISTANCE ||
            accents.any { hueDistance(color, it) < MIN_ACCENT_HUE_DISTANCE }
        ) continue
        accents.add(color)
        if (accents.size == 2) break
    }
    return CoverColors(seed.toInt(), accents.map(Hct::toInt))
}

private fun CoverSwatch.isNearHue(other: CoverSwatch): Boolean =
    hueDistance(color, other.color) <= NEIGHBOR_HUE_DEGREES

private fun hueDistance(first: Hct, second: Hct): Double {
    val delta = abs(first.hue - second.hue)
    return minOf(delta, 360.0 - delta)
}
