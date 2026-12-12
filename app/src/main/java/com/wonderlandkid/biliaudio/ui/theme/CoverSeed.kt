package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import kotlin.math.abs

internal val NEUTRAL_COVER_SEED = 0xFF777777.toInt()
private const val MIN_COLOR_COVERAGE = 0.15
private const val NEIGHBOR_HUE_DEGREES = 25.0
private const val MIN_ACCENT_COVERAGE = 0.0065
private const val MIN_ACCENT_HUE_DISTANCE = 24.0

internal data class CoverColors(
    val seed: Int,
    val accents: List<Int> = emptyList(),
    val toneSpread: Double = 0.0,
    val coverage: List<Double> = emptyList(),
)

private data class CoverSwatch(val color: Hct, val population: Int)

internal fun coverColorsFromPixels(pixels: IntArray): CoverColors? {
    val opaquePixels = pixels.filter { (it ushr 24) >= 200 }.toIntArray()
    if (opaquePixels.isEmpty()) return null

    val swatches = QuantizerCelebi.quantize(opaquePixels, maxColors = 24)
        .map { (argb, population) -> CoverSwatch(Hct.fromInt(argb), population) }
    val seedCandidates = swatches.filter { it.color.chroma >= 18.0 && it.color.tone in 14.0..94.0 }

    // 用同色系的总面积选组，再取组内面积最大的原色，避免小色块因处在色相交界而变成种子。
    val dominantGroup = seedCandidates
        .map { candidate -> seedCandidates.filter { candidate.isNearHue(it) } }
        .maxByOrNull { group -> group.sumOf(CoverSwatch::population) }
    val seed = dominantGroup
        ?.takeIf { it.sumOf(CoverSwatch::population) >= opaquePixels.size * MIN_COLOR_COVERAGE }
        ?.maxBy(CoverSwatch::population)?.color
    val accents = ArrayList<Hct>(2)
    val coverage = ArrayList<Double>(2)
    val minPopulation = opaquePixels.size * MIN_ACCENT_COVERAGE
    val candidates = swatches
        .filter { it.population >= minPopulation && it.color.chroma >= 13.0 && it.color.tone in 25.0..95.0 }
        .sortedByDescending(CoverSwatch::population)
    for (swatch in candidates) {
        val color = swatch.color
        if ((seed != null && hueDistance(color, seed) < MIN_ACCENT_HUE_DISTANCE) ||
            accents.any { hueDistance(color, it) < MIN_ACCENT_HUE_DISTANCE }
        ) continue
        accents.add(color)
        coverage.add(swatch.population.toDouble() / opaquePixels.size)
        if (accents.size == 2) break
    }
    val meanTone = swatches.sumOf { it.color.tone * it.population } / opaquePixels.size
    val toneSpread = swatches.sumOf { abs(it.color.tone - meanTone) * it.population } / opaquePixels.size
    return CoverColors(seed?.toInt() ?: NEUTRAL_COVER_SEED, accents.map(Hct::toInt), toneSpread, coverage)
}

private fun CoverSwatch.isNearHue(other: CoverSwatch): Boolean =
    hueDistance(color, other.color) <= NEIGHBOR_HUE_DEGREES

private fun hueDistance(first: Hct, second: Hct): Double {
    val delta = abs(first.hue - second.hue)
    return minOf(delta, 360.0 - delta)
}
