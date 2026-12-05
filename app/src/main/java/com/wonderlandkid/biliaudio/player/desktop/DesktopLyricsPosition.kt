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
 * 锁定态小锁的独立窗口位置：优先右侧、左侧、下方、上方，且小锁矩形不得与
 * 主歌词矩形相交。贴边时先在垂直于候选的方向夹紧；确实放不下返回 null，
 * 让用户改走媒体卡片/设置解锁，避免小锁盖住应穿透的正文。
 */
internal fun desktopLyricsLockPoint(
    available: DesktopLyricsBounds,
    mainX: Int,
    mainY: Int,
    mainWidth: Int,
    mainHeight: Int,
    lockSize: Int,
    gap: Int,
): DesktopLyricsPoint? {
    val size = lockSize.coerceAtLeast(0)
    val maxX = (available.right - size).coerceAtLeast(available.left)
    val maxY = (available.bottom - size).coerceAtLeast(available.top)
    fun inside(x: Int, y: Int): Boolean =
        x >= available.left && y >= available.top && x + size <= available.right && y + size <= available.bottom

    val rightX = mainX + mainWidth + gap
    if (rightX >= available.left && rightX + size <= available.right) {
        val y = mainY.coerceIn(available.top, maxY)
        if (inside(rightX, y)) return DesktopLyricsPoint(rightX, y)
    }
    val leftX = mainX - size - gap
    if (leftX >= available.left && leftX + size <= available.right) {
        val y = mainY.coerceIn(available.top, maxY)
        if (inside(leftX, y)) return DesktopLyricsPoint(leftX, y)
    }
    val belowY = mainY + mainHeight + gap
    if (belowY >= available.top && belowY + size <= available.bottom) {
        val x = mainX.coerceIn(available.left, maxX)
        if (inside(x, belowY)) return DesktopLyricsPoint(x, belowY)
    }
    val aboveY = mainY - size - gap
    if (aboveY >= available.top && aboveY + size <= available.bottom) {
        val x = mainX.coerceIn(available.left, maxX)
        if (inside(x, aboveY)) return DesktopLyricsPoint(x, aboveY)
    }
    // 所有候选都放不下：不再回退到正文内，交给上层隐藏小锁。
    return null
}
