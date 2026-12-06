package com.wonderlandkid.biliaudio.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test

class SequentialShuffleOrderTest {
    @Test
    fun `walks forward and backward in queue order`() {
        val order = SequentialShuffleOrder(4)
        assertEquals(4, order.length)
        assertEquals(0, order.firstIndex)
        assertEquals(3, order.lastIndex)
        assertEquals(1, order.getNextIndex(0))
        assertEquals(3, order.getNextIndex(2))
        assertEquals(C.INDEX_UNSET, order.getNextIndex(3))
        assertEquals(2, order.getPreviousIndex(3))
        assertEquals(C.INDEX_UNSET, order.getPreviousIndex(0))
    }

    @Test
    fun `empty order has no first or last`() {
        val order = SequentialShuffleOrder(0)
        assertEquals(0, order.length)
        assertEquals(C.INDEX_UNSET, order.firstIndex)
        assertEquals(C.INDEX_UNSET, order.lastIndex)
    }

    @Test
    fun `clone operations keep a sequential traversal`() {
        assertEquals(6, SequentialShuffleOrder(5).cloneAndInsert(2, 1).length)
        assertEquals(3, SequentialShuffleOrder(5).cloneAndRemove(1, 2).length)
        assertEquals(0, SequentialShuffleOrder(5).cloneAndClear().length)
    }
}
