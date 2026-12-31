package com.wonderlandkid.biliaudio.data.impl

import android.media.MediaCodecList
import android.media.MediaFormat
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.BiliApiException
import com.wonderlandkid.biliaudio.data.model.ResolvedStreams
import com.wonderlandkid.biliaudio.data.net.BiliApi
import com.wonderlandkid.biliaudio.data.net.StreamSelector
import com.wonderlandkid.biliaudio.data.repository.MediaStreamResolver
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.util.Diag
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

/** 解析登录态可用的音轨；有时效的流地址按分 P 与音质偏好复用。见 docs/API_NOTES.md。 */
class MediaStreamResolverImpl(
    private val biliApi: BiliApi,
    private val settingsRepository: SettingsRepository,
) : MediaStreamResolver {

    private data class CacheEntry(
        val streams: ResolvedStreams,
        val fetchedAtMs: Long,
        val preference: AudioQualityPreference,
    )

    // 多 P 专辑同一 albumId 下每首曲目有不同 cid，缓存键必须带 cid。
    private val cache = ConcurrentHashMap<Pair<Long, Long>, CacheEntry>()

    private val supportsFlac by lazy {
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS)
                .findDecoderForFormat(MediaFormat.createAudioFormat("audio/flac", 96_000, 2)) != null
        }.getOrDefault(false)
    }

    @Volatile
    private var lastCookieSnapshot: String = biliApi.cookieSnapshot()

    override suspend fun resolve(
        album: Album,
        forceRefresh: Boolean,
        forceStandardQuality: Boolean,
    ): ResolvedStreams {
        val configured = if (forceStandardQuality) {
            AudioQualityPreference.AUTO
        } else {
            settingsRepository.settings.value.audioQuality
        }
        return resolveWithPreference(album, forceRefresh, configured, forceStandardQuality)
    }

    // 探测不覆盖播放器的选流缓存，增强请求失败也不重试普通音轨。
    override suspend fun hasHiRes(album: Album): Boolean {
        val dash = biliApi.playurl(album.bvid, album.cid, forceRefresh = false, includeHiRes = true).dash
            ?: throw BiliApiException("未返回 DASH 音轨")
        val choice = StreamSelector.selectEnhanced(dash)
            ?: throw BiliApiException("未返回音频地址")
        return choice.qualityId == StreamSelector.HI_RES_ID
    }

    override suspend fun resolveForHiResUpgrade(album: Album): ResolvedStreams {
        if (!supportsFlac) throw BiliApiException("此设备无法解码 Hi-Res FLAC 音轨")
        return resolveWithPreference(album, forceRefresh = true, configured = AudioQualityPreference.HI_RES)
    }

    private suspend fun resolveWithPreference(
        album: Album,
        forceRefresh: Boolean,
        configured: AudioQualityPreference,
        forceStandardQuality: Boolean = false,
    ): ResolvedStreams {
        dropCacheIfSessionChanged()
        val preference = if (configured == AudioQualityPreference.HI_RES && !supportsFlac) {
            Diag.log(TAG, "hiRes decoder unsupported; fallback AUTO")
            AudioQualityPreference.AUTO
        } else {
            if (configured == AudioQualityPreference.HI_RES) {
                Diag.log(TAG, "hiRes decoder supported")
            }
            configured
        }
        if (!forceRefresh && album.id > 0L) {
            val cached = cache[album.id to album.cid]
            if (cached != null && cached.preference == preference && isFresh(cached)) {
                Diag.log(TAG, "resolve cache HIT album=${album.id} bvid=${album.bvid} cid=${album.cid}")
                return cached.streams
            }
        }

        val startMs = System.currentTimeMillis()
        Diag.log(
            TAG,
            "resolve START album=${album.id} bvid=${album.bvid} cid=${album.cid} " +
                "force=$forceRefresh forceStd=$forceStandardQuality",
        )
        val audio = resolveAudio(album, forceRefresh, preference)
            ?: throw BiliApiException("未获取到可用的音频流（视频可能已失效或需要大会员）")

        val now = System.currentTimeMillis()
        val streams = ResolvedStreams(
            audioUrl = audio.url,
            audioQualityId = audio.qualityId,
            audioQualityLabel = audio.label,
            expiresAtEpochMs = now + CACHE_TTL_MS,
            headers = biliApi.mediaHeaders(),
            alternateAudioUrls = audio.alternateUrls,
        )
        if (album.id > 0L) {
            cache[album.id to album.cid] = CacheEntry(streams = streams, fetchedAtMs = now, preference = preference)
        }
        Diag.log(
            TAG,
            "resolve DONE in ${System.currentTimeMillis() - startMs}ms " +
                "audio=${audio.qualityId}(${audio.label}) codecs=${audio.codecs.ifBlank { "?" }} " +
                "mime=${audio.mimeType ?: "?"}",
        )
        return streams
    }

    private suspend fun resolveAudio(
        album: Album,
        forceRefresh: Boolean,
        preference: AudioQualityPreference,
    ): StreamSelector.AudioChoice? {
        if (preference == AudioQualityPreference.HI_RES) {
            val enhanced = try {
                biliApi.playurl(album.bvid, album.cid, forceRefresh, includeHiRes = true).dash
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Diag.log(TAG, "Hi-Res request failed; retry standard DASH: ${e.javaClass.simpleName}")
                null
            }
            enhanced?.let { dash ->
                val flac = dash.flac?.audio
                Diag.log(
                    TAG,
                    "hiRes offered audioId=${flac?.id} " +
                        "codecs=${flac?.codecs?.ifBlank { "?" } ?: "?"} " +
                        "mime=${flac?.mimeType ?: "?"}",
                )
                val selected = StreamSelector.selectEnhanced(dash)
                if (selected != null) return selected
                Diag.log(TAG, "hiRes no FLAC selected; fallback standard DASH")
            }
        }
        val dash = biliApi.playurl(album.bvid, album.cid, forceRefresh).dash
            ?: throw BiliApiException("该视频不支持 DASH 音频流，暂时无法播放")
        return StreamSelector.selectAudio(dash.audio, preference)
    }

    override fun invalidate(albumId: Long) {
        cache.keys.removeIf { it.first == albumId }
        Diag.log(TAG, "resolve invalidate album=$albumId")
    }

    /** 清空全部流缓存（登录/退出时由 AuthRepository 回调）。 */
    fun invalidateAll() {
        cache.clear()
        Diag.log(TAG, "resolve invalidateAll")
    }

    private fun dropCacheIfSessionChanged() {
        val snapshot = biliApi.cookieSnapshot()
        if (snapshot != lastCookieSnapshot) {
            cache.clear()
            lastCookieSnapshot = snapshot
            Diag.log(TAG, "cache dropped: login/session changed")
        }
    }

    private fun isFresh(entry: CacheEntry): Boolean {
        val now = System.currentTimeMillis()
        return now - entry.fetchedAtMs < CACHE_TTL_MS && entry.streams.expiresAtEpochMs > now
    }

    companion object {
        private const val TAG = "Resolver"

        /** 播放地址缓存时长（API_NOTES：URL 约 2 小时有效，缓存建议 ≤30 分钟）。 */
        const val CACHE_TTL_MS = 30 * 60 * 1000L
    }
}
