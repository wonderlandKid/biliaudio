package com.wonderlandkid.biliaudio.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTextTest {

    @Test
    fun `去除编号、分P和组合前缀`() {
        val titles = listOf(
            "1. 晴天", "1.晴天", "01、晴天", "02: 晴天", "3）晴天", "01_晴天", "2_晴天",
            "（3）晴天", "(3) 晴天", "【7】晴天", "[12] 晴天", "<5>晴天",
            "P1 晴天", "p2.晴天", "第1首 晴天", "第三曲：晴天", "No.1 晴天", "Track 3 晴天",
            "P1 01、晴天", "(2) 3. 晴天", "第1首 P2 07.晴天",
            "1. - 晴天", "  02、  晴天  ",
        )
        for (title in titles) {
            assertEquals("清洗 '$title'", "晴天", LyricsText.cleanTitle(title))
        }
    }

    @Test
    fun cleanTitle_stripsAlbumPrefixNumberSegment() {
        // B 站多 P 导入的分曲标题常为「专辑前缀_编号_歌名」
        assertEquals("以父之名", LyricsText.cleanTitle("葉惠美_01_以父之名"))
        assertEquals("Come Together", LyricsText.cleanTitle("Abbey Road_01_Come Together"))
        assertEquals("晴天", LyricsText.cleanTitle("周杰伦 02 晴天"))
        assertEquals("晴天", LyricsText.cleanTitle("周杰伦_02_晴天"))
    }

    @Test
    fun cleanTitle_keepsTitlesThatStartWithDigits() {
        // 「7 Years」「1973」「24K Magic」都是真实歌名，不能当序号剥掉
        assertEquals("7 Years", LyricsText.cleanTitle("7 Years"))
        assertEquals("1973", LyricsText.cleanTitle("1973"))
        assertEquals("24K Magic", LyricsText.cleanTitle("24K Magic"))
        assertEquals("1.5", LyricsText.cleanTitle("1.5"))
    }

    @Test
    fun cleanTitle_handlesBlankAndBomAndFallback() {
        assertEquals("", LyricsText.cleanTitle(""))
        assertEquals("", LyricsText.cleanTitle("   \n\t"))
        assertEquals("晴天", LyricsText.cleanTitle("\uFEFF  晴天  "))
        // 只有序号没有歌名时回退原文，不返回空串
        assertEquals("1.", LyricsText.cleanTitle("1."))
    }

    @Test
    fun cleanTitle_keepsPlainTitleUntouched() {
        assertEquals("晴天", LyricsText.cleanTitle("晴天"))
        assertEquals("告白气球", LyricsText.cleanTitle("  告白气球 "))
        assertEquals("夜に駆ける", LyricsText.cleanTitle("夜に駆ける"))
    }
}
