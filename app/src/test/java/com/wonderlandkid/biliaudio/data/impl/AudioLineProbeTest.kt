package com.wonderlandkid.biliaudio.data.impl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 缓存下载选线的纯逻辑单测（地址形态取自真实 playurl 的 baseUrl/backupUrl）。 */
class AudioLineProbeTest {

    private fun score(
        url: String,
        bytes: Long,
        transferMs: Long,
        complete: Boolean = true,
        valid: Boolean = true,
        firstByteMs: Long = 100L,
    ) = LineScore(url, AudioLineLogic.hostOf(url), bytes, transferMs, firstByteMs, complete, valid)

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
    fun `完整样本优先于更快的异常断开样本`() {
        // 收到首包就断开：速度算出来很高，但样本无效
        val broken = score("https://broken.example/1", bytes = 16 * 1024, transferMs = 1, complete = false, valid = false)
        val full = score("https://full.example/2", bytes = 128 * 1024, transferMs = 40)
        val slowFull = score("https://slow.example/3", bytes = 128 * 1024, transferMs = 500)
        assertEquals(listOf(full, slowFull), AudioLineLogic.ranked(listOf(broken, slowFull, full)))
    }

    @Test
    fun `没有完整样本时只比较有效部分样本`() {
        val partial = score("https://partial.example/1", bytes = 48 * 1024, transferMs = 2_000, complete = false)
        val broken = score("https://broken.example/2", bytes = 16 * 1024, transferMs = 1, complete = false, valid = false)
        assertEquals(listOf(partial), AudioLineLogic.ranked(listOf(broken, partial)))
        assertTrue(AudioLineLogic.ranked(listOf(broken)).isEmpty())
    }

    @Test
    fun `ordered 在排名后附带未测候补线路`() {
        val a = "https://a.example/1"
        val b = "https://b.example/2"
        val c = "https://c.example/3"
        val bScore = score(b, bytes = 128 * 1024, transferMs = 40)
        val aScore = score(a, bytes = 16 * 1024, transferMs = 1, complete = false, valid = false)
        val ordered = AudioLineLogic.ordered(listOf(aScore, bScore), listOf(a, b, c))
        assertEquals(listOf(b, a, c), ordered.map { it.url })
        assertEquals(listOf(131_072L * 25, null, null), ordered.map { it.bytesPerSecond })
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
