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
 * 横向位置以可用区域内的中心为锚。纵向预留译文空间，保持主行位置稳定。
 */
internal fun desktopLyricsPoint(
    available: DesktopLyricsBounds,
    viewWidth: Int,
    mainOnlyHeight: Int,
    heightWithTranslation: Int,
    savedXFraction: Float?,
    savedYFraction: Float?,
    bottomMarginPx: Int,
): DesktopLyricsPoint {
    val minY = available.top
    val maxY = (available.bottom - heightWithTranslation).coerceAtLeast(minY)
    val rangeY = maxY - minY
    val centerX = available.left + (savedXFraction ?: 0.5f).coerceIn(0f, 1f) * available.width
    val y = if (savedYFraction != null) {
        minY + (savedYFraction.coerceIn(0f, 1f) * rangeY).roundToInt()
    } else {
        available.bottom - mainOnlyHeight - bottomMarginPx
    }
    return DesktopLyricsPoint(
        x = desktopLyricsLeftForCenter(available, viewWidth, centerX),
        y = y.coerceIn(minY, maxY),
    )
}

internal fun desktopLyricsLeftForCenter(available: DesktopLyricsBounds, width: Int, centerX: Float): Int =
    (centerX - width / 2f).roundToInt()
        .coerceIn(available.left, (available.right - width).coerceAtLeast(available.left))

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
