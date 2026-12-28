package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct

internal data class CoverGlowPalette(val base: Int, val fields: List<Int>)

internal fun coverGlowPalette(colors: CoverColors, dark: Boolean): CoverGlowPalette {
    val seed = Hct.fromInt(colors.seed)
    val neutral = colors.seed == NEUTRAL_COVER_SEED
    val chroma = if (neutral) 0.0 else (seed.chroma * 0.42).coerceAtMost(29.0)
    val tone = if (dark) 19.0 else 91.0
    val spread = (3.0 + colors.toneSpread / 7.0).coerceAtMost(6.0)
    val base = Hct.from(seed.hue, chroma * 0.70, tone).toInt()
    val accents = colors.accents.map { argb ->
        val color = Hct.fromInt(argb)
        Hct.from(color.hue, (color.chroma * 0.95).coerceAtMost(36.0), tone).toInt()
    }
    // 同色或灰阶封面用明暗差形成层次，同时压住歌词底色的明度范围。
    val light = Hct.from(seed.hue, chroma * 0.55, tone + spread).toInt()
    val rich = Hct.from(seed.hue, chroma, tone - spread).toInt()
    val fallback = listOf(light, rich, light)
    return CoverGlowPalette(base, fallback.mapIndexed { i, neutralField ->
        val color = accents.getOrNull(i) ?: return@mapIndexed neutralField
        val coverage = colors.coverage.getOrNull(i) ?: return@mapIndexed color
        val t = ((coverage - 0.0065) / (0.08 - 0.0065)).coerceIn(0.0, 1.0)
        blendField(neutralField, color, (t * t * (3 - 2 * t)).toFloat())
    })
}

// 与 ColorUtils.blendARGB 一样按 sRGB 通道截断，便于在 JVM 上验证实际混色结果。
private fun blendField(from: Int, to: Int, weight: Float): Int {
    fun channel(shift: Int): Int {
        val start = (from ushr shift) and 255
        val end = (to ushr shift) and 255
        return ((1f - weight) * start + weight * end).toInt() shl shift
    }
    return channel(24) or channel(16) or channel(8) or channel(0)
}

internal const val GridSize = 5

// 每个控制点取邻域加权平均，保留大色块的位置，滤掉封面文字。
internal fun sampleGlowGrid(pixels: IntArray, side: Int, fallback: Int): List<Int> {
    val radius = side * 0.32
    return List(GridSize * GridSize) { index ->
        val cx = (index % GridSize + 0.5) * side / GridSize
        val cy = (index / GridSize + 0.5) * side / GridSize
        var total = 0.0
        var red = 0.0
        var green = 0.0
        var blue = 0.0
        pixels.forEachIndexed { i, pixel ->
            val dx = i % side + 0.5 - cx
            val dy = i / side + 0.5 - cy
            val w = 1 - (dx * dx + dy * dy) / (radius * radius)
            if (w > 0 && pixel ushr 24 >= 200) {
                val weight = w * w
                total += weight
                red += (pixel shr 16 and 255) * weight
                green += (pixel shr 8 and 255) * weight
                blue += (pixel and 255) * weight
            }
        }
        if (total == 0.0) fallback else (0xff000000.toInt() or
            ((red / total + 0.5).toInt() shl 16) or ((green / total + 0.5).toInt() shl 8) or
            (blue / total + 0.5).toInt())
    }
}

internal fun meshColors(grid: List<Int>, dark: Boolean): IntArray {
    val samples = grid.map(Hct::fromInt)
    val mean = samples.map { it.tone }.average()
    // 弱彩色封面靠明暗分层，保留原有亮度边界，不给灰阶补色。
    val contrast = 0.25 + 0.18 * (1.0 - samples.map { it.chroma }.average() / 20.0).coerceIn(0.0, 1.0)
    return IntArray(grid.size) { i ->
        val sample = samples[i]
        val delta = ((sample.tone - mean) * contrast).coerceIn(-6.0, 6.0)
        Hct.from(sample.hue, (sample.chroma * 0.75).coerceAtMost(39.0), (if (dark) 19 else 91) + delta).toInt()
    }
}
