package com.wonderlandkid.biliaudio.ui.theme

import com.materialkolor.hct.Hct

/** 先缩图再分轴柔化，保留色块位置。小封面像素和边缘透明区域合成到中性灰。 */
internal fun softenedCoverPixels(source: IntArray, sourceSize: Int): IntArray {
    val size = sourceSize / 2
    val pixels = IntArray(size * size) { index ->
        val x = index % size * 2
        val y = index / size * 2
        val top = y * sourceSize + x
        val bottom = top + sourceSize
        val left = mixPixels(opaqueCoverPixel(source[top]), opaqueCoverPixel(source[bottom]))
        val right = mixPixels(opaqueCoverPixel(source[top + 1]), opaqueCoverPixel(source[bottom + 1]))
        mixPixels(left, right)
    }
    val horizontal = blurCoverAxis(pixels, size, horizontal = true)
    return blurCoverAxis(horizontal, size, horizontal = false)
}

private val blurWeights = intArrayOf(1, 4, 6, 4, 1)

private fun blurCoverAxis(pixels: IntArray, size: Int, horizontal: Boolean): IntArray =
    IntArray(pixels.size) { index ->
        val x = index % size
        val y = index / size
        var red = 0
        var green = 0
        var blue = 0
        for ((offset, weight) in blurWeights.withIndex()) {
            val delta = offset - blurWeights.size / 2
            val sampleX = if (horizontal) (x + delta).coerceIn(0, size - 1) else x
            val sampleY = if (horizontal) y else (y + delta).coerceIn(0, size - 1)
            val color = pixels[sampleY * size + sampleX]
            red += channel(color, 16) * weight
            green += channel(color, 8) * weight
            blue += channel(color, 0) * weight
        }
        rgb((red + 8) / 16, (green + 8) / 16, (blue + 8) / 16)
    }

private fun mixPixels(a: Int, b: Int): Int = rgb(
    (channel(a, 16) + channel(b, 16) + 1) / 2,
    (channel(a, 8) + channel(b, 8) + 1) / 2,
    (channel(a, 0) + channel(b, 0) + 1) / 2,
)

private fun opaqueCoverPixel(argb: Int): Int {
    val alpha = argb ushr 24
    if (alpha == 255) return argb
    fun overGray(shift: Int): Int = (channel(argb, shift) * alpha + 119 * (255 - alpha) + 127) / 255
    return rgb(overGray(16), overGray(8), overGray(0))
}

private fun channel(argb: Int, shift: Int): Int = (argb ushr shift) and 0xff

private fun rgb(red: Int, green: Int, blue: Int): Int =
    0xff000000.toInt() or (red shl 16) or (green shl 8) or blue

internal fun coverGlowColor(argb: Int, dark: Boolean): Int {
    val source = Hct.fromInt(argb)
    val lightness = source.tone / 100
    // 约束背景全部像素的相对明度，给同一套歌词前景留出对比度。
    val tone = if (dark) 9.0 + lightness * 16.0 else 82.0 + lightness * 14.0
    if (source.chroma < 6.0) return Hct.from(source.hue, 0.0, tone).toInt()
    return Hct.from(source.hue, (source.chroma * 0.65).coerceAtMost(48.0), tone).toInt()
}
