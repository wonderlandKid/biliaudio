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
}
