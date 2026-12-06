package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/** 全屏标题槽的排版计划：标题行数与上下间距。 */
internal data class ExpandedHeadingPlan(
    val titleLines: Int,
    val headingGapPx: Int,
    val bottomGapPx: Int,
)

/**
 * 全屏标题槽只由视口、字号和固定控件高度决定，与曲名长短无关；空间不足时先压缩间距，
 * 仍不够再降为单行标题，避免封面位置随标题行数跳动。
 */
internal fun expandedHeadingPlan(
    viewportHeightPx: Int,
    headingY: Int,
    twoLineHeightPx: Int,
    oneLineHeightPx: Int,
    controlsHeightPx: Int,
    bottomInsetPx: Int,
    estimatedSeekAreaPx: Int,
    minCoverSidePx: Int,
    headingGapPx: Int,
    tightHeadingGapPx: Int,
    bottomGapPx: Int,
    tightBottomGapPx: Int,
): ExpandedHeadingPlan {
    fun availableCover(topPx: Int, gapPx: Int): Int = viewportHeightPx - topPx -
        controlsHeightPx - bottomInsetPx - gapPx - estimatedSeekAreaPx

    val twoLineNormal = availableCover(headingY + twoLineHeightPx + headingGapPx, bottomGapPx)
    if (twoLineNormal >= minCoverSidePx) {
        return ExpandedHeadingPlan(2, headingGapPx, bottomGapPx)
    }
    val twoLineTight = availableCover(headingY + twoLineHeightPx + tightHeadingGapPx, tightBottomGapPx)
    if (twoLineTight >= minCoverSidePx) {
        return ExpandedHeadingPlan(2, tightHeadingGapPx, tightBottomGapPx)
    }
    return ExpandedHeadingPlan(1, tightHeadingGapPx, tightBottomGapPx)
}

/** 只在两个布局端点取尺寸，避免手势中途被标题和控制区反复重排。 */
internal fun playerCoverBounds(
    compact: IntRect,
    expandedArea: IntRect,
    verticalPadding: Int,
    progress: Float,
    extraSideGap: Int = 0,
): IntRect {
    val expandedSide = minOf(
        expandedArea.width * 0.90f,
        (expandedArea.height - 2 * verticalPadding).coerceAtLeast(0) * 0.94f,
    ).roundToInt()
    val reservedSide = expandedArea.width - 2 * extraSideGap.coerceIn(0, expandedArea.width / 4)
    val sideWithTrim = minOf(expandedSide, reservedSide)
    val expandedX = expandedArea.left + (expandedArea.width - sideWithTrim) / 2
    val expandedY = expandedArea.top + (expandedArea.height - sideWithTrim) / 2

    val left = lerp(compact.left, expandedX, progress)
    val top = lerp(compact.top, expandedY, progress)
    val side = lerp(compact.width, sideWithTrim, progress)
    return IntRect(left, top, left + side, top + side)
}
