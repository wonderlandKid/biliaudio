package com.wonderlandkid.biliaudio.data.impl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 缓存下载选线的纯逻辑单测（地址形态取自真实 playurl 的 baseUrl/backupUrl）。 */
class AudioLineProbeTest {

    private fun score(url: String, bytes: Long, transferMs: Long, firstByteMs: Long = 100L) =
        LineScore(url, AudioLineLogic.hostOf(url), bytes, transferMs, firstByteMs)

    @Test
    fun `candidates 主备去重并按主机保留顺序`() {
        val primary = "https://upos-sz-mirrorhwo1.bilivideo.com/a?e=1"
        val alternates = listOf(
            // 同一主机的不同签名地址是同一线路
            "https://upos-sz-mirrorhwo1.bilivideo.com/a?e=2",
            "https://upos-sz-mirrorhw.bilivideo.com/a?e=3",
            "https://upos-sz-mirrorhwb.bilivideo.com/a?e=4",
            " ",
        )
        assertEquals(
            listOf(
                primary,
                "https://upos-sz-mirrorhw.bilivideo.com/a?e=3",
                "https://upos-sz-mirrorhwb.bilivideo.com/a?e=4",
            ),
            AudioLineLogic.candidates(primary, alternates),
        )
        assertEquals(listOf(primary), AudioLineLogic.candidates(primary, emptyList()))
    }

    @Test
    fun `fastest 按传输速度选择并跳过失败线路`() {
        val slow = score("https://slow.example/1", bytes = 48 * 1024, transferMs = 2_000)
        val fast = score("https://fast.example/2", bytes = 128 * 1024, transferMs = 20)
        val dead = score("https://dead.example/3", bytes = 0, transferMs = 1)
        assertEquals(fast, AudioLineLogic.fastest(listOf(slow, dead, fast)))
        assertEquals(fast, AudioLineLogic.fastest(listOf(fast, slow)))
        assertNull(AudioLineLogic.fastest(listOf(dead)))
        assertNull(AudioLineLogic.fastest(emptyList()))
    }

    @Test
    fun `速率按首字节后的传输窗口计算`() {
        val sample = score("https://x.example/a", bytes = 128 * 1024, transferMs = 40, firstByteMs = 300)
        assertEquals(131_072L * 25, sample.bytesPerSecond)
    }

    @Test
    fun `hostOf 解析非法地址不抛异常`() {
        assertEquals("upos-sz-mirrorhw.bilivideo.com", AudioLineLogic.hostOf("https://upos-sz-mirrorhw.bilivideo.com/x"))
        assertNull(AudioLineLogic.hostOf("not a url"))
        assertNull(AudioLineLogic.hostOf(""))
    }
}
