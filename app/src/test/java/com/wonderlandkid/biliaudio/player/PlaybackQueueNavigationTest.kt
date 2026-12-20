package com.wonderlandkid.biliaudio.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test

/** 锁住顺序/循环切歌下标边界与随机模式外的回退哨兵。 */
class PlaybackQueueNavigationTest {

    @Test
    fun sequentialForwardStopsAtEndAndWrapsOnlyOnRepeatAll() {
        assertEquals(1, adjacentQueueIndex(0, 3, repeatAll = false, forward = true))
        assertEquals(2, adjacentQueueIndex(1, 3, repeatAll = false, forward = true))
        assertEquals(C.INDEX_UNSET, adjacentQueueIndex(2, 3, repeatAll = false, forward = true))
        assertEquals(0, adjacentQueueIndex(2, 3, repeatAll = true, forward = true))
    }

    @Test
    fun sequentialBackwardStopsAtStartAndWrapsOnlyOnRepeatAll() {
        assertEquals(1, adjacentQueueIndex(2, 3, repeatAll = false, forward = false))
        assertEquals(0, adjacentQueueIndex(1, 3, repeatAll = false, forward = false))
        assertEquals(C.INDEX_UNSET, adjacentQueueIndex(0, 3, repeatAll = false, forward = false))
        assertEquals(2, adjacentQueueIndex(0, 3, repeatAll = true, forward = false))
    }
}
