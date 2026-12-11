package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct
import kotlin.math.exp
import kotlin.math.roundToInt

internal const val COVER_GLOW_SIZE = 32

internal fun coverGlowPixels(colors: CoverColors, dark: Boolean): IntArray {
    val seed = Hct.fromInt(colors.seed)
    val neutral = colors.seed == NEUTRAL_COVER_SEED
    val baseChroma = if (neutral) 0.0 else (seed.chroma * 0.32).coerceAtMost(24.0)
    val baseTone = if (dark) 19.0 else 91.0
    val soft = Hct.from(seed.hue, baseChroma * 0.42, baseTone + 3.0).toInt()
    val rich = Hct.from(seed.hue, baseChroma, baseTone - 3.0).toInt()
    val accents = colors.accents.map { argb ->
        val color = Hct.fromInt(argb)
        Hct.from(color.hue, (color.chroma * 0.88).coerceAtMost(32.0), baseTone).toInt()
    }

    return IntArray(COVER_GLOW_SIZE * COVER_GLOW_SIZE) { index ->
        val x = (index % COVER_GLOW_SIZE).toDouble() / (COVER_GLOW_SIZE - 1)
        val y = (index / COVER_GLOW_SIZE).toDouble() / (COVER_GLOW_SIZE - 1)
        val base = mix(soft, rich, 0.28 * x + 0.72 * y)
        // 宽色带的位置固定于背景，不继承封面主体、文字和角标的轮廓。
        val first = accents.getOrNull(0)?.let {
            mix(base, it, 0.80 * colorField(x, y, 0.09, 0.46))
        } ?: base
        accents.getOrNull(1)?.let {
            mix(first, it, 0.76 * colorField(x, y, 0.92, 0.61))
        } ?: first
    }
}

private fun colorField(x: Double, y: Double, centerX: Double, centerY: Double): Double {
    val dx = (x - centerX) / 0.48
    val dy = (y - centerY) / 0.64
    return exp(-(dx * dx + dy * dy))
}

private fun mix(a: Int, b: Int, weight: Double): Int {
    fun channel(shift: Int): Int {
        val from = (a ushr shift) and 0xff
        val to = (b ushr shift) and 0xff
        return (from + (to - from) * weight).roundToInt()
    }
    return 0xff000000.toInt() or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
