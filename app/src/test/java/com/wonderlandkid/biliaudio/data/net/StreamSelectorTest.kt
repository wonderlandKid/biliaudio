package com.wonderlandkid.biliaudio.data.net

import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.ui.settings.cacheEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** DASH 音频流选择单测（数据取自真实 playurl 响应）。 */
class StreamSelectorTest {

    private fun audio(id: Int, bandwidth: Long = 1000L, url: String? = "https://x/$id", backup: String? = null) =
        DashMedia(
            id = id,
            baseUrlCamel = url,
            backupUrlCamel = backup?.let { listOf(it) },
            bandwidth = bandwidth,
            codecs = "mp4a.40.2",
        )

    @Test
    fun `容量按分P选流累加且标准无损不套用下载大小`() {
        val dash = Dash(100, listOf(audio(30280, 240000)), DashFlac(audio(30251, 2000000)))
        val page = requireNotNull(StreamSelector.offer(dash))
        val pages = listOf(page, page)
        assertEquals(" · 约 6 MB", cacheEstimate(CacheQuality.AAC, 200000, pages))
        assertEquals(" · 约 50 MB", cacheEstimate(CacheQuality.HI_RES, 200000, pages))
        assertEquals(" · 约 16–31 MB", cacheEstimate(CacheQuality.LOSSLESS, 200000, pages))
        val ordinary = requireNotNull(StreamSelector.offer(dash.copy(flac = null)))
        assertEquals("", cacheEstimate(CacheQuality.HI_RES, 200000, pages + ordinary))
        assertNull(StreamSelector.offer(dash.copy(duration = 0))?.aacBytes)
    }

    @Test
    fun `自动音质选最高可用`() {
        val audios = listOf(audio(30216), audio(30280), audio(30232))
        val choice = StreamSelector.selectAudio(audios, AudioQualityPreference.AUTO)
        assertEquals(30280, choice?.qualityId)
        assertEquals("192K", choice?.label)
        assertEquals("https://x/30280", choice?.url)
    }

    @Test
    fun `Hi-Res 只在显式开启时优先选取并正常回退`() {
        val available = listOf(audio(30251), audio(30280))
        assertEquals(30251, StreamSelector.selectAudio(available, AudioQualityPreference.HI_RES)?.qualityId)
        assertEquals(30280, StreamSelector.selectAudio(available, AudioQualityPreference.AUTO)?.qualityId)
        assertEquals(30280, StreamSelector.selectAudio(listOf(audio(30280)), AudioQualityPreference.HI_RES)?.qualityId)
        assertNull(StreamSelector.selectAudio(listOf(audio(30251)), AudioQualityPreference.AUTO))
    }

    @Test
    fun `探测与下载只认有可用地址的 HiRes 音轨`() {
        val aac = listOf(audio(30280))
        val missing = DashFlac(audio(30251, url = " "))
        val backup = DashFlac(audio(30251, url = null, backup = "https://x/flac"))
        assertEquals(30251, StreamSelector.selectEnhanced(Dash(audio = aac, flac = backup))?.qualityId)
        assertEquals(30251, StreamSelector.selectEnhanced(Dash(audio = aac + audio(30251)))?.qualityId)
        assertEquals(30280, StreamSelector.selectEnhanced(Dash(audio = aac, flac = missing))?.qualityId)
        assertNull(StreamSelector.selectEnhanced(Dash(flac = missing)))
    }

    @Test
    fun `指定音质精确匹配`() {
        val audios = listOf(audio(30216), audio(30280), audio(30232))
        assertEquals(30280, StreamSelector.selectAudio(audios, AudioQualityPreference.HIGH)?.qualityId)
        assertEquals(30232, StreamSelector.selectAudio(audios, AudioQualityPreference.MEDIUM)?.qualityId)
        assertEquals(30216, StreamSelector.selectAudio(audios, AudioQualityPreference.LOW)?.qualityId)
    }

    @Test
    fun `指定音质缺失时降级`() {
        assertEquals(
            30232,
            StreamSelector.selectAudio(listOf(audio(30216), audio(30232)), AudioQualityPreference.HIGH)?.qualityId,
        )
        assertEquals(
            30216,
            StreamSelector.selectAudio(listOf(audio(30216)), AudioQualityPreference.MEDIUM)?.qualityId,
        )
        // 只要 192K 时选低音质偏好，回退到最高可用
        assertEquals(
            30280,
            StreamSelector.selectAudio(listOf(audio(30280)), AudioQualityPreference.LOW)?.qualityId,
        )
    }

    @Test
    fun `未知音质 id 兜底`() {
        val audios = listOf(audio(30100), audio(30101))
        assertEquals(30100, StreamSelector.selectAudio(audios, AudioQualityPreference.AUTO)?.qualityId)
    }

    @Test
    fun `没有可用音频返回 null`() {
        assertNull(StreamSelector.selectAudio(emptyList(), AudioQualityPreference.AUTO))
        assertNull(StreamSelector.selectAudio(listOf(audio(30280, url = null)), AudioQualityPreference.AUTO))
    }

    @Test
    fun `主地址缺失时使用备份地址`() {
        val choice = StreamSelector.selectAudio(
            listOf(audio(30280, url = null, backup = "https://backup/30280")),
            AudioQualityPreference.AUTO,
        )
        assertEquals("https://backup/30280", choice?.url)
    }

    @Test
    fun `保留备份地址供缓存下载选线`() {
        val choice = StreamSelector.selectAudio(
            listOf(audio(30280, url = "https://x/30280", backup = "https://backup/30280")),
            AudioQualityPreference.AUTO,
        )
        assertEquals("https://x/30280", choice?.url)
        assertEquals(listOf("https://backup/30280"), choice?.alternateUrls)
        // 主地址缺失回退到备份地址时不重复列入备用线路
        val fallback = StreamSelector.selectAudio(
            listOf(audio(30280, url = null, backup = "https://backup/30280")),
            AudioQualityPreference.AUTO,
        )
        assertEquals(emptyList<String>(), fallback?.alternateUrls)
    }
}
