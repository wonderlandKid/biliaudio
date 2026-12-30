package com.wonderlandkid.biliaudio.data.net

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsApiClientTest {
    @Test
    fun cloudSearch_readsArtworkWithoutSeparateAlbumLookup() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.encodedPath) {
                "/api/cloudsearch/pc" -> """{"code":200,"result":{"songs":[
                    {"id":1,"name":"认识你","ar":[{"name":"方大同"}],"dt":331240,
                     "al":{"name":"Soulboy","picUrl":"http://p2.music.126.net/a.jpg"}}
                ]}}"""
                "/api/song/lyric" -> """{"code":200,"lrc":{"lyric":"[00:01]test"}}"""
                else -> error("Unexpected request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val song = LyricsApiClient(client).search("认识你").single()
        assertEquals("方大同", song.artist)
        assertEquals("Soulboy", song.album)
        assertEquals(331, song.durationSec)
        assertEquals("https://p2.music.126.net/a.jpg?param=144y144", song.albumArt)
        assertNull(netEaseImage("https://p2.music.126.net.example.org/a.jpg"))
    }

    @Test
    fun albumSearch_usesSeparateFieldsAndKeepsTimedStudioLyrics() = runBlocking {
        val api = apiWithResponse { url ->
            assertEquals("lrclib.net", url.host)
            assertEquals("/api/search", url.encodedPath)
            assertEquals("晴天", url.queryParameter("track_name"))
            assertEquals("葉惠美 & 精選", url.queryParameter("album_name"))
            assertNull(url.queryParameter("q"))
        }

        val candidates = api.searchLrclib(" 晴天 ", " 葉惠美 & 精選 ", live = false)

        assertEquals(listOf(-1L), candidates.map { it.id })
    }

    @Test
    fun liveSearch_keepsGenericFallbackAndReadsLiveAlbumMetadata() = runBlocking {
        val api = apiWithResponse { url ->
            assertEquals("晴天 Live", url.queryParameter("q"))
            assertNull(url.queryParameter("album_name"))
        }

        val candidates = api.searchLrclib("晴天", album = "", live = true)

        assertEquals(listOf(-2L), candidates.map { it.id })
    }

    @Test
    fun netEaseSearch_fetchesTimedLyricsOverHttpsAndSkipsInstrumentals() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            assertEquals("https", url.scheme)
            assertEquals("music.163.com", url.host)
            assertEquals("https://music.163.com", request.header("Referer"))
            val payload = when (url.encodedPath) {
                "/api/cloudsearch/pc" -> """{"code":503}"""
                "/api/search/get" -> {
                    assertEquals("A & B", url.queryParameter("s"))
                    assertEquals("1", url.queryParameter("type"))
                    """{"code":200,"result":{"songs":[
                        {"id":1,"name":"A & B","artists":[{"name":"Artist"}],"album":{"name":"Album"},"duration":123450},
                        {"id":2,"name":"Instrumental"}
                    ]}}"""
                }
                "/api/song/lyric" -> {
                    assertEquals("-1", url.queryParameter("lv"))
                    assertEquals("1", url.queryParameter("tv"))
                    when (url.queryParameter("id")) {
                        "1" -> """{"code":200,"lrc":{"lyric":"[00:01.2][00:04.20]Hello"},"tlyric":{"lyric":"[00:01.200][00:04.2]你好"}}"""
                        "2" -> """{"code":200,"pureMusic":true,"lrc":{"lyric":"[00:01]纯音乐，请欣赏"}}"""
                        else -> error("Unexpected song ID")
                    }
                }
                else -> error("Unexpected URL path")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(payload.toResponseBody()).build()
        }.build()

        val song = LyricsApiClient(client).search(" A & B ").single()

        assertEquals(1L, song.id)
        assertEquals("Artist", song.artist)
        assertEquals("Album", song.album)
        assertEquals(123, song.durationSec)
        assertEquals("[0:01.200]Hello\n[0:01.200]你好\n[0:04.200]Hello\n[0:04.200]你好\n", song.rawLyrics)
        assertEquals(2, com.wonderlandkid.biliaudio.data.lyrics.LyricsParser.parse(song.rawLyrics).lines.size)
    }

    @Test
    fun netEaseLrc_ignoresOrphanTranslationsAndCreditOnlyInstrumental() {
        assertNull(NetEaseLrc.merge("[00:00]作曲：甲\n[00:01]纯音乐，请欣赏", ""))
        assertNull(NetEaseLrc.merge("""{"t":0}""", "[00:01]Translation"))
        assertEquals(
            "[0:00.000]Main\n[0:00.000]译文\n",
            NetEaseLrc.merge("[00:00]作词：甲\n[00:00]Main", "[00:00]译文\n[00:01]孤立"),
        )
    }

    @Test
    fun translationAlignment_reservesExactRowsAndRejectsAmbiguousTimes() {
        val main = "[00:01]A\n[00:01.4]B"
        assertEquals("[0:01.000]A\n[0:01.000]甲\n[0:01.400]B\n[0:01.400]乙\n",
            NetEaseLrc.merge(main, "[00:00.9]旧\n[00:01]甲\n[00:01.2]歧义\n[00:01.45]乙"))
        val original = (1..4).joinToString("\n") { "[00:0$it]A" }
        val translated = (1..4).joinToString("\n") { "[00:0$it.8]甲" }
        assertEquals(4, NetEaseLrc.merge(original, translated)!!.count { it == '甲' })
    }

    private fun apiWithResponse(verifyUrl: (HttpUrl) -> Unit): LyricsApiClient {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            verifyUrl(request.url)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(
                    """
                        [
                          {"id":1,"trackName":"晴天","albumName":"葉惠美","syncedLyrics":"[00:01.00]一句"},
                          {"id":2,"trackName":"晴天","albumName":"台北演唱會","syncedLyrics":"[00:02.00]一句"},
                          {"id":3,"trackName":"晴天","albumName":"葉惠美","plainLyrics":"一句"}
                        ]
                    """.trimIndent().toResponseBody(),
                )
                .build()
        }.build()
        return LyricsApiClient(client)
    }
}
