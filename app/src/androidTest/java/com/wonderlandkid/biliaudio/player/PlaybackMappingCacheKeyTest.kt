package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 设备端验证 Media3 媒体项携带的缓存键。
 *
 * `customCacheKey` 会作为 `DataSpec.key` 传给 ResolvingDataSource，FLAC 输入缓冲恢复靠它
 * 把降级限制到当前媒体项。JVM 单测里 android.net.Uri 是替身，无法构造 LocalConfiguration，
 * 因此这条断言放在仪器测试中执行。
 */
@RunWith(AndroidJUnit4::class)
class PlaybackMappingCacheKeyTest {

    @Test
    fun mediaItemCarriesMediaIdAsDataSourceKey() {
        val album = Album(
            id = 1, bvid = "test", cid = 123, title = "专辑",
            artist = "艺术家", coverUrl = "", durationMs = 1000,
        )
        val track = Track(id = 2, albumId = 1, index = 0, title = "曲目", startMs = 0, endMs = 1000)
        val entries = PlaybackMapping.buildQueueEntries(album, listOf(track))
        val queue = PlaybackQueue(album, entries)
        val item = PlaybackQueueBuilder(null).build(queue, generation = 1, preview = null).mediaItems.single()

        assertEquals("biliaudio://queue/1/1/123", item.localConfiguration?.uri.toString())
        assertEquals("曲目", item.mediaMetadata.title)
        assertEquals("艺术家", item.mediaMetadata.artist)
        assertEquals("专辑", item.mediaMetadata.albumTitle)
        assertEquals(1000L, item.clippingConfiguration.endPositionMs)
        assertEquals("biliaudio:track:2", item.mediaId)
        assertEquals("biliaudio:track:2", item.localConfiguration?.customCacheKey)
    }
}
