package com.wonderlandkid.biliaudio.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetEaseCoverSearchTest {
    @Test fun coversUseHttpsAndKeepArtistsAndExistingParameters() {
        val items = parseCoverResults("""
            {"code":200,"result":{"albums":[
              {"name":"A","artists":[{"name":"甲"},{"name":"乙"}],"picUrl":"http://p1.music.126.net/a.jpg?v=1"},
              {"name":"B","artist":{"name":"丙"},"picUrl":"https://p2.music.126.net/b.jpg?param=50y50"},
              {"name":"C","picUrl":"https://p2.music.126.net/b.jpg"},
              {"name":"D","picUrl":"https://p2.music.126.net.example.com/c.jpg"},
              {"name":"E","picUrl":null}
            ]}}
        """)
        assertEquals(listOf("甲 / 乙", "丙"), items.map { it.artist })
        assertEquals("https://p1.music.126.net/a.jpg?v=1&param=240y240", items[0].thumbnailUrl)
        assertEquals("https://p2.music.126.net/b.jpg?param=1080y1080", items[1].imageUrl)
        assertEquals("https://music.163.com", coverReferer("p1.music.126.net"))
        assertEquals(BiliConstants.REFERER, coverReferer("i0.hdslb.com"))
    }

    @Test fun noMatchesAndServiceErrorsAreDistinct() {
        assertTrue(parseCoverResults("""{"code":200,"result":{"albumCount":0}}""").isEmpty())
        for (body in listOf("bad json", """{"code":403}""", """{"code":200}""")) {
            assertTrue(runCatching { parseCoverResults(body) }.isFailure)
        }
    }
}
