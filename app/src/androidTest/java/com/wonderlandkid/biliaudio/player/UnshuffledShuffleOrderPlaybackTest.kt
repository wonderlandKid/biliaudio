package com.wonderlandkid.biliaudio.player

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 设备端验证：预洗牌队列使用 Media3 内置顺序遍历器时，删除媒体项后
 * 队列长度、当前项和下一首仍与剩余可见队列一致。
 */
@RunWith(AndroidJUnit4::class)
class UnshuffledShuffleOrderPlaybackTest {

    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun removingLastItemKeepsRemainingQueueTraversable() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val player = ExoPlayer.Builder(instrumentation.targetContext).build()
            try {
                player.setMediaItems(
                    listOf(
                        MediaItem.fromUri("asset:///cp8-a"),
                        MediaItem.fromUri("asset:///cp8-b"),
                        MediaItem.fromUri("asset:///cp8-c"),
                    ),
                    0,
                    0L,
                )
                player.shuffleModeEnabled = true
                player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(3))

                player.removeMediaItem(2)

                assertEquals(2, player.mediaItemCount)
                assertEquals(2, player.shuffleOrder.length)
                assertEquals(0, player.currentMediaItemIndex)
                assertEquals(1, player.nextMediaItemIndex)
                player.seekToNextMediaItem()
                assertEquals(1, player.currentMediaItemIndex)
            } finally {
                player.release()
            }
        }
    }
}
