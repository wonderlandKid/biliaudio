package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.net.BiliConstants
import com.wonderlandkid.biliaudio.data.net.coverReferer
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * 播放层（音频 / 封面）共用的 OkHttp 客户端与请求头工具。
 *
 * B 站媒体 CDN 对请求头校验严格：**缺少 Referer / UA 会 403**（见 docs/API_NOTES.md）。
 * 请求统一由 [mediaHeadersInterceptor] 覆写 UA + Referer（会替换同名头，包括重复头；
 * Cookie 等其他头原样保留）。[mergeHeaders] 合并解析结果时同名键以传入结果为准，
 * 但实际发出前 UA / Referer 仍会被拦截器覆写。
 */
internal object MediaHttp {

    /** 无状态共享拦截器，供播放与图片客户端复用。 */
    val mediaHeadersInterceptor: Interceptor = Interceptor { chain ->
        val request = chain.request().newBuilder()
            .header("User-Agent", BiliConstants.USER_AGENT)
            .header("Referer", coverReferer(chain.request().url.host))
            .build()
        chain.proceed(request)
    }

    /** 拉流 / 拉取封面用的 OkHttp 客户端（超时适中，避免卡住播放启动）。 */
    fun createClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(mediaHeadersInterceptor)
        .build()

    /** 兜底请求头。 */
    fun baseHeaders(): Map<String, String> = mapOf(
        "User-Agent" to BiliConstants.USER_AGENT,
        "Referer" to BiliConstants.REFERER,
    )

    /** 合并兜底头与解析结果中的请求头（[headers] 优先）。 */
    fun mergeHeaders(headers: Map<String, String>): Map<String, String> =
        if (headers.isEmpty()) baseHeaders() else baseHeaders() + headers
}
