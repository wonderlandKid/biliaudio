package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.net.BiliConstants
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** 媒体请求头拦截器：无网络，用下游拦截器截获最终请求。 */
class MediaHttpHeadersTest {
    @Test
    fun `覆盖缺省自定义重复 UA Referer 并保留 Cookie`() {
        var captured: Request? = null
        val client = MediaHttp.createClient().newBuilder().addInterceptor { chain ->
            captured = chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body("ok".toResponseBody()).build()
        }.build()
        val cases = listOf<Pair<(Request.Builder.() -> Unit), List<String>>>(
            Pair({}, emptyList()),
            Pair({
                header("User-Agent", "custom-ua").header("Referer", "https://example.test")
                    .header("Cookie", "SESSDATA=abc; bili_jct=def")
            }, listOf("SESSDATA=abc; bili_jct=def")),
            Pair({
                addHeader("User-Agent", "ua-1").addHeader("User-Agent", "ua-2")
                    .addHeader("Referer", "https://r1.test").addHeader("Referer", "https://r2.test")
                    .addHeader("Cookie", "a=1").addHeader("Cookie", "b=2")
            }, listOf("a=1", "b=2")),
        )
        cases.forEach { (configure, cookies) ->
            captured = null
            val request = Request.Builder().url("http://localhost/media").apply(configure).build()
            client.newCall(request).execute().use { }
            val seen = requireNotNull(captured)
            assertEquals(listOf(BiliConstants.USER_AGENT), seen.headers("User-Agent"))
            assertEquals(listOf(BiliConstants.REFERER), seen.headers("Referer"))
            assertEquals(cookies, seen.headers("Cookie"))
        }
    }
}
