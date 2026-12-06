package com.wonderlandkid.biliaudio.player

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
        val spec = TrackPlaySpec(
            albumId = 1L,
            trackId = 2L,
            mediaId = "biliaudio:track:2",
            audioUrl = "biliaudio://queue/1/1/123",
            title = "曲目",
            artist = "艺术家",
            albumTitle = "专辑",
            coverUrl = "",
            clipStartMs = 0L,
            clipEndMs = 1_000L,
        )

        val item = PlaybackMapping.toMediaItem(spec, artworkData = null)

        assertEquals("biliaudio:track:2", item.mediaId)
        assertEquals("biliaudio:track:2", item.localConfiguration?.customCacheKey)
    }
}
