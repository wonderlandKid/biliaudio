package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerCoverLayoutTest {
    private val compact = IntRect(8, 10, 56, 58)

    @Test
    fun `cover starts moving and growing with the first part of the gesture`() {
        val expandedArea = IntRect(16, 96, 384, 580)

        assertEquals(compact, playerCoverBounds(compact, expandedArea, 8, 0f))
        assertEquals(IntRect(11, 26, 87, 102), playerCoverBounds(compact, expandedArea, 8, 0.1f))
        assertEquals(IntRect(21, 91, 211, 281), playerCoverBounds(compact, expandedArea, 8, 0.5f))
        assertEquals(IntRect(34, 172, 365, 503), playerCoverBounds(compact, expandedArea, 8, 1f))
    }

    @Test
    fun `cover stays square even when expanded height limits the artwork`() {
        val expandedArea = IntRect(16, 96, 384, 156)

        assertEquals(IntRect(179, 105, 220, 146), playerCoverBounds(compact, expandedArea, 8, 1f))
        val midpoint = playerCoverBounds(compact, expandedArea, 8, 0.5f)
        assertEquals(midpoint.width, midpoint.height)
    }
    @Test
    fun `expanded artwork leaves a centered 48 pixel control gap on a narrow viewport`() {
        val expandedArea = IntRect(16, 96, 304, 560)
        val cover = playerCoverBounds(compact, expandedArea, 8, 1f, extraSideGap = 32)

        assertEquals(48, cover.left)
        assertEquals(48, 320 - cover.right)
        assertEquals(cover.width, cover.height)
    }

    @Test
    fun `expanded heading keeps two lines with normal gaps on a tall viewport`() {
        val plan = headingPlan(viewportHeightPx = 1920)

        assertEquals(2, plan.titleLines)
        assertEquals(22, plan.headingGapPx)
        assertEquals(88, plan.bottomGapPx)
    }

    @Test
    fun `expanded heading compresses gaps before dropping a title line`() {
        val plan = headingPlan(viewportHeightPx = 1185)

        assertEquals(2, plan.titleLines)
        assertEquals(11, plan.headingGapPx)
        assertEquals(22, plan.bottomGapPx)
    }

    @Test
    fun `expanded heading falls back to one line on a landscape viewport`() {
        val plan = headingPlan(viewportHeightPx = 1080)

        assertEquals(1, plan.titleLines)
        assertEquals(11, plan.headingGapPx)
        assertEquals(22, plan.bottomGapPx)
    }

    @Test
    fun `expanded heading falls back to one line for large fonts in landscape`() {
        val plan = headingPlan(
            viewportHeightPx = 1080,
            twoLineHeightPx = 555,
            oneLineHeightPx = 335,
            estimatedSeekAreaPx = 231,
        )

        assertEquals(1, plan.titleLines)
    }

    private fun headingPlan(
        viewportHeightPx: Int,
        twoLineHeightPx: Int = 280,
        oneLineHeightPx: Int = 170,
        estimatedSeekAreaPx: Int = 187,
    ) = expandedHeadingPlan(
        viewportHeightPx = viewportHeightPx,
        headingY = 88,
        twoLineHeightPx = twoLineHeightPx,
        oneLineHeightPx = oneLineHeightPx,
        controlsHeightPx = 220,
        bottomInsetPx = 0,
        estimatedSeekAreaPx = estimatedSeekAreaPx,
        minCoverSidePx = 330,
        headingGapPx = 22,
        tightHeadingGapPx = 11,
        bottomGapPx = 88,
        tightBottomGapPx = 22,
    )
}
