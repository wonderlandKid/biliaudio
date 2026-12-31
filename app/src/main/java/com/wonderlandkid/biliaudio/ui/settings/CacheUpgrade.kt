package com.wonderlandkid.biliaudio.ui.settings

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.*
import com.wonderlandkid.biliaudio.ui.album.CacheService
import com.wonderlandkid.biliaudio.ui.probeHiRes
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class UpgradePage(val album: Album, val original: CachedAudio, val download: Long?)

internal data class UpgradePlan(
    val pages: List<UpgradePage>,
    val standard: Int, val unavailable: Int, val unknown: Int,
)

internal suspend fun planUpgrade(
    entries: List<Pair<Album, CachedAudio>>,
    probe: suspend (Album) -> AudioOffer?,
): UpgradePlan {
    var standard = 0
    var unavailable = 0
    var unknown = 0
    val pages = entries.distinctBy { it.second.bvid to it.second.cid }.mapNotNull { (album, audio) ->
        currentCoroutineContext().ensureActive()
        val page = album.copy(cid = audio.cid, page = audio.page.takeIf { it > 0 } ?: album.page)
        val snapshot = audio.copy(page = page.page)
        when {
            audio.audioQualityId == STANDARD_FLAC_ID -> { standard++; null }
            audio.isHiRes -> UpgradePage(page, snapshot, 0)
            else -> {
                val offer = probe(page)
                when {
                    offer == null -> { unknown++; null }
                    !offer.hasHiRes -> { unavailable++; null }
                    else -> UpgradePage(page, snapshot, offer.hiResBytes)
                }
            }
        }
    }
    return UpgradePlan(pages, standard, unavailable, unknown)
}

internal data class UpgradeRun(
    val total: Int,
    val done: Int = 0,
    val failed: List<UpgradePage> = emptyList(),
    val current: UpgradePage? = null,
    val progress: CacheDownloadProgress? = null,
    val result: String? = null,
)

internal class CacheUpgrade(
    private val context: Context, private val scope: CoroutineScope,
    private val cache: AudioCacheRepository, private val albums: AlbumRepository,
    private val resolver: MediaStreamResolver,
) {
    private val state = MutableStateFlow<UpgradeRun?>(null)
    val run = state.asStateFlow()
    private var job: Job? = null

    suspend fun scan(report: (Int, Int) -> Unit): UpgradePlan {
        val entries = cache.listCached().flatMap { group ->
            val album = albums.getAlbum(group.albumId)
                ?.takeIf { !it.isLocal && it.bvid == group.bvid } ?: return@flatMap emptyList()
            val durations = albums.getTracks(album.id).groupBy { it.sourceCid.takeIf { id -> id > 0 } ?: album.cid }
            cache.listCachedPages(group).map { audio ->
                val ms = durations[audio.cid]?.sumOf { it.durationMs } ?: album.durationMs
                album.copy(durationMs = ms) to audio
            }
        }
        var checked = 0
        val count = entries.count { !it.second.isHiRes && it.second.audioQualityId != STANDARD_FLAC_ID }
        return planUpgrade(entries) {
            report(++checked, count)
            resolver.probeHiRes(it)
        }
    }

    fun cancel() = job?.cancel()
    fun reset() { if (state.value?.result != null) state.value = null }

    fun start(pages: List<UpgradePage>) {
        if (pages.isEmpty() || job?.isCompleted == false) return
        job = scope.launch {
            var batch = UpgradeRun(pages.size)
            state.value = batch
            Diag.log("Cache", "batch start pages=${pages.size}")
            var result = "处理完成"
            try {
                CacheService.during(context) {
                    for (page in pages) {
                        ensureActive()
                        batch = batch.copy(current = page)
                        state.value = batch
                        try {
                            val saved = cache.cache(page.album, emptyList(), CacheQuality.LOSSLESS, page.original) {
                                state.value = batch.copy(progress = it)
                            }.single()
                            check(saved.audioQualityId == STANDARD_FLAC_ID)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Diag.log("Cache", "batch cid=${page.album.cid} failed ${e.javaClass.simpleName}")
                            batch = batch.copy(failed = batch.failed + page)
                        }
                        batch = batch.copy(done = batch.done + 1)
                    }
                }
            } catch (e: CancellationException) {
                result = "已取消"
                throw e
            } catch (e: Exception) {
                result = "任务中断，请重新扫描"
            } finally {
                state.value = batch.copy(current = null, result = result)
                Diag.log("Cache", "batch $result done=${batch.done} failed=${batch.failed.size}")
            }
        }
    }
}
