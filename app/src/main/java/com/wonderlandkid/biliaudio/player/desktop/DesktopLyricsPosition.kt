package com.wonderlandkid.biliaudio.player.desktop

import kotlin.math.roundToInt

internal data class DesktopLyricsPoint(val x: Int, val y: Int)

/**
 * 计算窗口左上角：有保存的归一化位置就按新屏幕尺寸映射，否则默认底部居中；
 * 最后夹在可见范围内（视图比屏幕大时取 0）。
 */
internal fun desktopLyricsPoint(
    screenWidth: Int,
    screenHeight: Int,
    viewWidth: Int,
    viewHeight: Int,
    savedXFraction: Float?,
    savedYFraction: Float?,
    bottomMarginPx: Int,
): DesktopLyricsPoint {
    val maxX = (screenWidth - viewWidth).coerceAtLeast(0)
    val maxY = (screenHeight - viewHeight).coerceAtLeast(0)
    val x = if (savedXFraction != null) {
        (savedXFraction.coerceIn(0f, 1f) * maxX).roundToInt()
    } else {
        maxX / 2
    }
    val y = if (savedYFraction != null) {
        (savedYFraction.coerceIn(0f, 1f) * maxY).roundToInt()
    } else {
        (maxY - bottomMarginPx).coerceAtLeast(0)
    }
    return DesktopLyricsPoint(
        x = x.coerceIn(0, maxX),
        y = y.coerceIn(0, maxY),
    )
}
