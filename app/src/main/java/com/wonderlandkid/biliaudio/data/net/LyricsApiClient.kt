package com.wonderlandkid.biliaudio.data.net

import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.lyrics.LyricsMatcher
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** 在线歌词 API 客户端（OkHttp + kotlinx.serialization）；接口与降级规则见 docs/LYRICS.md，失败返回空列表。 */
class LyricsApiClient(
    private val client: OkHttpClient = defaultClient(),
) {

    /** 网易云先返回歌曲元数据，再为有限数量的候选按 ID 取歌词。 */
    suspend fun search(title: String, artist: String = ""): List<OnlineLyricCandidate> = coroutineScope {
        val trackName = title.trim()
        if (trackName.isEmpty()) return@coroutineScope emptyList()
        val query = listOf(artist.trim(), trackName).filter(String::isNotEmpty).joinToString(" ")
        suspend fun findSongs(path: String): List<NetEaseSong> {
            val searchUrl = NETEASE.toHttpUrl().newBuilder()
                .addPathSegments(path)
                .addQueryParameter("s", query)
                .addQueryParameter("type", "1")
                .addQueryParameter("limit", "5")
                .build()
            return requestNetEase<NetEaseSearch>(searchUrl, "搜索")
                ?.takeIf { it.code == 200 }
                ?.result?.songs.orEmpty()
                .filter { it.id > 0 && it.name.isNotBlank() }
                .distinctBy { it.id }
                .take(5)
        }
        val songs = findSongs("api/cloudsearch/pc").ifEmpty { findSongs("api/search/get") }
        songs.map { song ->
            async {
                val lyricUrl = NETEASE.toHttpUrl().newBuilder()
                    .addPathSegments("api/song/lyric")
                    .addQueryParameter("id", song.id.toString())
                    .addQueryParameter("lv", "-1")
                    .addQueryParameter("tv", "1")
                    .build()
                val response = requestNetEase<NetEaseLyric>(lyricUrl, "取词")
                    ?.takeIf { it.code == 200 && !it.pureMusic && !it.nolyric }
                    ?: return@async null
                val lyrics = NetEaseLrc.merge(response.lrc?.lyric.orEmpty(), response.tlyric?.lyric.orEmpty())
                    ?: return@async null
                OnlineLyricCandidate(
                    id = song.id,
                    name = song.name.trim(),
                    artist = song.artists.orEmpty().map { it.name.trim() }.filter(String::isNotEmpty).joinToString(" / "),
                    albumArt = netEaseImage(song.album?.picUrl)?.netEaseThumbnail(144).orEmpty(),
                    album = song.album?.name.orEmpty().trim(),
                    durationSec = (song.duration.coerceAtLeast(0) / 1000).toInt(),
                    rawLyrics = lyrics,
                )
            }
        }.awaitAll().filterNotNull()
    }

    private suspend inline fun <reified T> requestNetEase(url: HttpUrl, stage: String): T? =
        try {
            val request = Request.Builder().url(url).header("Referer", NETEASE).build()
            val body = suspendCancellableCoroutine<String?> { continuation ->
                val call = client.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                if (it.isSuccessful) it.body.string() else {
                                    Diag.log(TAG, "网易云${stage} HTTP ${it.code}")
                                    null
                                }
                            }
                        }
                        continuation.resumeWith(result)
                    }
                })
            }
            body?.let { BiliJson.instance.decodeFromString<T>(it) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Diag.log(TAG, "网易云${stage}失败 type=${error.javaClass.simpleName}")
            null
        }

    /** LRCLIB 组合搜索与现场补搜共用时间轴过滤。 */
    suspend fun searchLrclib(title: String, album: String, live: Boolean): List<OnlineLyricCandidate> =
        withContext(Dispatchers.IO) {
            val trackName = title.trim()
            if (trackName.isEmpty()) return@withContext emptyList()
            val albumName = album.trim()
            val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().apply {
                if (albumName.isNotEmpty()) {
                    addQueryParameter("track_name", trackName)
                    addQueryParameter("album_name", albumName)
                } else {
                    addQueryParameter("q", "$trackName Live")
                }
            }.build()
            val mode = if (albumName.isNotEmpty()) "album" else "live"
            val request = Request.Builder().url(url).header("User-Agent", "BiliAudio/Android").build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Diag.log(TAG, "LRCLIB $mode search HTTP ${response.code}")
                        return@withContext emptyList()
                    }
                    BiliJson.instance.decodeFromString<List<LrcLibRecord>>(response.body.string())
                        .mapNotNull { record ->
                            val lyrics = record.syncedLyrics?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                            val recordLive = LyricsMatcher.isLive(record.trackName) || LyricsMatcher.isLive(record.albumName)
                            if (recordLive != live) return@mapNotNull null
                            OnlineLyricCandidate(
                                id = -record.id,
                                name = record.trackName,
                                artist = record.artistName,
                                album = record.albumName,
                                durationSec = record.duration.toInt(),
                                rawLyrics = lyrics,
                            )
                        }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Diag.log(TAG, "LRCLIB $mode search failed type=${error.javaClass.simpleName}")
                emptyList()
            }
        }

    @Serializable
    private data class LrcLibRecord(
        val id: Long,
        val trackName: String,
        val artistName: String = "",
        val albumName: String = "",
        val duration: Double = 0.0,
        val syncedLyrics: String? = null,
    )

    companion object {
        private const val NETEASE = "https://music.163.com"

        private const val TAG = "LyricsApi"
        private const val TIMEOUT_SECONDS = 10L

        /** 歌词接口超时（连接/读取/整体均 10s，避免弱网下长时间卡住切歌流程）。 */
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followSslRedirects(false)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    }

    @Serializable
    private data class NetEaseSearch(val code: Int, val result: NetEaseResult? = null)

    @Serializable
    private data class NetEaseResult(val songs: List<NetEaseSong>? = null)

    @Serializable
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private data class NetEaseSong(
        val id: Long = 0,
        val name: String = "",
        @JsonNames("ar") val artists: List<NetEaseName>? = null,
        @JsonNames("al") val album: NetEaseName? = null,
        @JsonNames("dt") val duration: Long = 0,
    )

    @Serializable
    private data class NetEaseName(val name: String = "", val picUrl: String? = null)

    @Serializable
    private data class NetEaseLyric(
        val code: Int,
        val lrc: NetEaseText? = null,
        val tlyric: NetEaseText? = null,
        val pureMusic: Boolean = false,
        val nolyric: Boolean = false,
    )

    @Serializable
    private data class NetEaseText(val lyric: String? = null)
}
