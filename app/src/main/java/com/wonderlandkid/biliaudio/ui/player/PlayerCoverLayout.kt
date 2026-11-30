package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/** 只在两个布局端点取尺寸，避免手势中途被标题和控制区反复重排。 */
internal fun playerCoverBounds(
    compact: IntRect,
    expandedArea: IntRect,
    verticalPadding: Int,
    progress: Float,
): IntRect {
    val expandedSide = minOf(
        expandedArea.width * 0.90f,
        (expandedArea.height - 2 * verticalPadding).coerceAtLeast(0) * 0.94f,
    ).roundToInt()
    val expandedX = expandedArea.left + (expandedArea.width - expandedSide) / 2
    val expandedY = expandedArea.top + (expandedArea.height - expandedSide) / 2

    val left = lerp(compact.left, expandedX, progress)
    val top = lerp(compact.top, expandedY, progress)
    val side = lerp(compact.width, expandedSide, progress)
    return IntRect(left, top, left + side, top + side)
}
