package com.wonderlandkid.biliaudio.player.desktop

import kotlin.math.roundToInt

internal data class DesktopLyricsPoint(val x: Int, val y: Int)

/** 窗口实际可用的屏幕区域（已扣系统栏与挖孔）。坐标是整屏坐标。 */
internal data class DesktopLyricsBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * 计算窗口左上角：有保存的归一化位置就按新可用区域映射，否则默认可用区域底部居中；
 * 最后夹在可用区域内（视图比可用区域大时贴左上）。
 */
internal fun desktopLyricsPoint(
    available: DesktopLyricsBounds,
    viewWidth: Int,
    viewHeight: Int,
    savedXFraction: Float?,
    savedYFraction: Float?,
    bottomMarginPx: Int,
): DesktopLyricsPoint {
    val minX = available.left
    val maxX = (available.right - viewWidth).coerceAtLeast(minX)
    val minY = available.top
    val maxY = (available.bottom - viewHeight).coerceAtLeast(minY)
    val rangeX = maxX - minX
    val rangeY = maxY - minY
    val x = if (savedXFraction != null) {
        minX + (savedXFraction.coerceIn(0f, 1f) * rangeX).roundToInt()
    } else {
        minX + rangeX / 2
    }
    val y = if (savedYFraction != null) {
        minY + (savedYFraction.coerceIn(0f, 1f) * rangeY).roundToInt()
    } else {
        (maxY - bottomMarginPx).coerceAtLeast(minY)
    }
    return DesktopLyricsPoint(
        x = x.coerceIn(minX, maxX),
        y = y.coerceIn(minY, maxY),
    )
}

/** 键盘可见时把词窗临时抬到键盘上方：已不重叠保持原位，空间不足贴顶。 */
internal fun desktopLyricsYWithIme(pointY: Int, viewHeight: Int, imeTopPx: Int?): Int =
    if (imeTopPx != null && pointY + viewHeight > imeTopPx) {
        (imeTopPx - viewHeight).coerceAtLeast(0)
    } else {
        pointY
    }

/** 留 0.001 余量，确保窗口 alpha 严格不高于系统遮挡阈值；阈值可为 0。 */
internal fun lockedAlphaForThreshold(threshold: Float): Float {
    val safe = threshold.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    return (safe - 0.001f).coerceAtLeast(0f)
}

/** 调色盘优先放在正文下方，靠近底边时翻到上方，始终保持正文锚点不变。 */
internal fun desktopLyricsPalettePoint(
    available: DesktopLyricsBounds,
    lyrics: DesktopLyricsBounds,
    width: Int,
    height: Int,
    gap: Int,
): DesktopLyricsPoint? {
    if (width > available.width || height > available.height) return null
    val centeredX = lyrics.left + (lyrics.width - width) / 2
    val x = centeredX.coerceIn(available.left, available.right - width)
    val below = lyrics.bottom + gap
    val above = lyrics.top - height - gap
    return when {
        below + height <= available.bottom -> DesktopLyricsPoint(x, below)
        above >= available.top -> DesktopLyricsPoint(x, above)
        else -> null
    }
}
