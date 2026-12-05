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

/** 留 0.001 余量，确保窗口 alpha 严格不高于系统遮挡阈值；阈值可为 0。 */
internal fun lockedAlphaForThreshold(threshold: Float): Float {
    val safe = threshold.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    return (safe - 0.001f).coerceAtLeast(0f)
}

/**
 * 锁定态小锁的独立窗口位置：优先贴在歌词右侧，其次左侧、下方、上方；
 * 都放不下时以歌词左上为基准夹在安全区域内；正常空间下小锁窗口不与歌词窗口重叠。
 */
internal fun desktopLyricsLockPoint(
    available: DesktopLyricsBounds,
    mainX: Int,
    mainY: Int,
    mainWidth: Int,
    mainHeight: Int,
    lockSize: Int,
    gap: Int,
): DesktopLyricsPoint {
    val size = lockSize.coerceAtLeast(0)
    val rightX = mainX + mainWidth + gap
    val leftX = mainX - size - gap
    val belowY = mainY + mainHeight + gap
    val aboveY = mainY - size - gap
    val candidates = listOf(
        DesktopLyricsPoint(rightX, mainY),
        DesktopLyricsPoint(leftX, mainY),
        DesktopLyricsPoint(mainX, belowY),
        DesktopLyricsPoint(mainX, aboveY),
    )
    candidates.firstOrNull { point ->
        point.x >= available.left && point.x + size <= available.right &&
            point.y >= available.top && point.y + size <= available.bottom
    }?.let { return it }
    val maxX = (available.right - size).coerceAtLeast(available.left)
    val maxY = (available.bottom - size).coerceAtLeast(available.top)
    return DesktopLyricsPoint(
        x = mainX.coerceIn(available.left, maxX),
        y = mainY.coerceIn(available.top, maxY),
    )
}
