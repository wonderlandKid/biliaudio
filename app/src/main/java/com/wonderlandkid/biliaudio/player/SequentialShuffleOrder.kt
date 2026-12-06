package com.wonderlandkid.biliaudio.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * 顺序化的 [ShuffleOrder]：在随机模式下按队列原始顺序前进/后退。
 *
 * 歌手页「随机播放」已经由调用方洗好队列；若把队列交给 Media3 的默认随机序，会再洗一次，
 * 导致可见队列与下一首不一致。该实现只用于这次已洗牌的队列，普通队列仍用默认随机序。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SequentialShuffleOrder(private val size: Int) : ShuffleOrder {
    init {
        require(size >= 0) { "size must be >= 0" }
    }

    override fun getLength(): Int = size

    override fun getNextIndex(index: Int): Int =
        if (index + 1 in 0 until size) index + 1 else C.INDEX_UNSET

    override fun getPreviousIndex(index: Int): Int =
        if (index - 1 in 0 until size) index - 1 else C.INDEX_UNSET

    override fun getLastIndex(): Int = if (size > 0) size - 1 else C.INDEX_UNSET

    override fun getFirstIndex(): Int = if (size > 0) 0 else C.INDEX_UNSET

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder =
        SequentialShuffleOrder(size + insertionCount.coerceAtLeast(0))

    override fun cloneAndRemove(indexFrom: Int, indexTo: Int): ShuffleOrder {
        val removed = (indexTo - indexFrom + 1).coerceAtLeast(0)
        return SequentialShuffleOrder((size - removed).coerceAtLeast(0))
    }

    override fun cloneAndClear(): ShuffleOrder = SequentialShuffleOrder(0)
}
