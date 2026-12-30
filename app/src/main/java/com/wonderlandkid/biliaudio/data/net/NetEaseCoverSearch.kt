package com.wonderlandkid.biliaudio.data.net

import com.wonderlandkid.biliaudio.data.repository.CoverCandidate
import com.wonderlandkid.biliaudio.util.readBounded
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private const val NETEASE = "https://music.163.com"
private const val LIMIT = 20

internal fun coverReferer(host: String) =
    if (host.endsWith(".music.126.net")) NETEASE else BiliConstants.REFERER

internal suspend fun OkHttpClient.searchNetEaseCovers(query: String): List<CoverCandidate> =
    withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val url = "$NETEASE/api/search/get".toHttpUrl().newBuilder()
            .addQueryParameter("s", query.trim())
            .addQueryParameter("type", "10")
            .addQueryParameter("limit", LIMIT.toString())
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", BiliConstants.USER_AGENT)
            .header("Referer", NETEASE).build()
        newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val bytes = response.body.byteStream().readBounded(2 * 1024 * 1024, "搜索结果过大")
            parseCoverResults(bytes.decodeToString())
        }
    }

internal fun netEaseImage(raw: String?) = raw?.toHttpUrlOrNull()
    ?.takeIf { it.host.endsWith(".music.126.net") && (it.port == 80 || it.port == 443) }

internal fun HttpUrl.netEaseThumbnail(edge: Int) = newBuilder().scheme("https").port(443)
    .setQueryParameter("param", "${edge}y$edge").build().toString()

internal fun parseCoverResults(body: String): List<CoverCandidate> {
    val root = Json.parseToJsonElement(body).jsonObjectOrNull()
    if (root?.intOrNull("code") != 200) throw IOException("封面搜索不可用")
    val result = root.objectOrNull("result") ?: throw IOException("搜索响应缺少结果")
    return result.arrayOrNull("albums").orEmpty().mapNotNull { item ->
        val album = item.jsonObjectOrNull() ?: return@mapNotNull null
        val title = album.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val image = netEaseImage(album.stringOrNull("picUrl")) ?: return@mapNotNull null
        val artists = album.arrayOrNull("artists").orEmpty().mapNotNull {
            it.jsonObjectOrNull()?.stringOrNull("name")?.trim()?.takeIf(String::isNotBlank)
        }.joinToString(" / ").ifBlank { album.objectOrNull("artist")?.stringOrNull("name").orEmpty() }
        CoverCandidate(title, artists, image.netEaseThumbnail(240), image.netEaseThumbnail(1080))
    }.distinctBy { it.imageUrl }.take(LIMIT)
}
