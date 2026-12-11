package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct

internal data class CoverGlowPalette(val base: Int, val fields: List<Int>)

internal fun coverGlowPalette(colors: CoverColors, dark: Boolean): CoverGlowPalette {
    val seed = Hct.fromInt(colors.seed)
    val neutral = colors.seed == NEUTRAL_COVER_SEED
    val chroma = if (neutral) 0.0 else (seed.chroma * 0.42).coerceAtMost(29.0)
    val tone = if (dark) 19.0 else 91.0
    val spread = (2.0 + colors.toneSpread / 7.0).coerceAtMost(6.0)
    val base = Hct.from(seed.hue, chroma * 0.70, tone).toInt()
    val accents = colors.accents.map { argb ->
        val color = Hct.fromInt(argb)
        Hct.from(color.hue, (color.chroma * 0.95).coerceAtMost(36.0), tone).toInt()
    }
    // 同色或灰阶封面用明暗差形成层次，同时压住歌词底色的明度范围。
    val light = Hct.from(seed.hue, chroma * 0.55, tone + spread).toInt()
    val rich = Hct.from(seed.hue, chroma, tone - spread).toInt()
    return CoverGlowPalette(base, listOf(accents.getOrElse(0) { light }, accents.getOrElse(1) { rich }, light))
}
