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
