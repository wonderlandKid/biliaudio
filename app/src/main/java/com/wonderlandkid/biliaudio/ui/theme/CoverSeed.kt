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

    // 只让有足够封面面积支撑的色相主导主题。临近色相合计面积，保留代表色本身。
    val dominant = swatches
        .map { candidate ->
            val population = swatches.sumOf { neighbor ->
                val delta = abs(candidate.color.hue - neighbor.color.hue)
                if (minOf(delta, 360.0 - delta) <= NEIGHBOR_HUE_DEGREES) neighbor.population else 0
            }
            candidate to population
        }
        .maxWithOrNull(compareBy({ it.second }, { it.first.population }))
        ?: return NEUTRAL_COVER_SEED
    val (swatch, population) = dominant
    if (population < opaquePixels.size * MIN_COLOR_COVERAGE) return NEUTRAL_COVER_SEED
    return Hct.from(swatch.color.hue, swatch.color.chroma.coerceAtMost(38.0), 52.0).toInt()
}
