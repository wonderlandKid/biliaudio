package com.wonderlandkid.biliaudio.ui.settings

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.update
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.*
import com.wonderlandkid.biliaudio.ui.album.CacheService
import com.wonderlandkid.biliaudio.ui.probeHiRes
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class UpgradePage(val album: Album, val original: CachedAudio, val download: Long?)

// 只恢复当时选中的文件版本，不能按专辑重新扩展选择。
internal fun CachedAudio.upgradeKey(albumId: Long) =
    "$albumId:$bvid:$cid:$audioQualityId:$bytes:$cachedAtMs"

internal data class UpgradePlan(
    val pages: List<UpgradePage>,
    val standard: Int, val unavailable: Int, val unknown: Int,
)

internal suspend fun planUpgrade(
    entries: List<Pair<Album, CachedAudio>>,
    selection: Set<String> = emptySet(),
    probe: suspend (Album) -> AudioOffer?,
): UpgradePlan {
    var standard = 0
    var unavailable = 0
    var unknown = 0
    val pages = entries.distinctBy { it.second.bvid to it.second.cid }.mapNotNull { (album, audio) ->
        currentCoroutineContext().ensureActive()
        if (selection.isNotEmpty() && audio.upgradeKey(album.id) !in selection) return@mapNotNull null
        val page = album.copy(cid = audio.cid, page = audio.page.takeIf { it > 0 } ?: album.page)
        val snapshot = audio.copy(page = page.page)
        when {
            audio.audioQualityId == STANDARD_FLAC_ID -> { standard++; null }
            audio.isHiRes -> UpgradePage(page, snapshot, 0)
            selection.isNotEmpty() -> UpgradePage(page, snapshot, null)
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

internal data class UpgradeStage(
    val page: UpgradePage,
    val fraction: Float? = null,
    val speed: Double? = null,
    val waiting: Boolean = false,
    val seconds: Long? = null,
)

internal data class UpgradeRun(
    val total: Int,
    val done: Int = 0,
    val failed: List<UpgradePage> = emptyList(),
    val download: UpgradeStage? = null,
    val conversion: UpgradeStage? = null,
    val result: String? = null,
    val stalled: Boolean = false,
)

internal class CacheUpgrade(
    private val context: Context, private val scope: CoroutineScope,
    private val cache: AudioCacheRepository, private val albums: AlbumRepository,
    private val resolver: MediaStreamResolver,
) {
    private val state = MutableStateFlow<UpgradeRun?>(null)
    val run = state.asStateFlow()
    private var job: Job? = null

    private val history by lazy { context.getSharedPreferences("cache_upgrade", Context.MODE_PRIVATE) }

    suspend fun pending() = withContext(Dispatchers.IO) {
        history.getStringSet("pages", null).orEmpty()
    }

    private suspend fun save(pages: List<UpgradePage>) = withContext(Dispatchers.IO) {
        val keys = pages.mapTo(mutableSetOf()) { it.original.upgradeKey(it.album.id) }
        check(history.edit().putStringSet("pages", keys.ifEmpty { null }).commit())
    }

    suspend fun scan(selection: Set<String>, report: (Int, Int) -> Unit): UpgradePlan {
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
        val plan = planUpgrade(entries, selection) {
            report(++checked, count)
            resolver.probeHiRes(it)
        }
        if (selection.isNotEmpty() && plan.pages.isEmpty()) save(emptyList())
        return plan
    }

    fun cancel() = job?.cancel()
    fun reset() { if (state.value?.result != null) state.value = null }

    fun start(pages: List<UpgradePage>) {
        if (pages.isEmpty() || job?.isCompleted == false) return
        job = scope.launch {
            state.value = UpgradeRun(pages.size)
            Diag.log("Cache", "batch start pages=${pages.size}")
            var result = "处理完成"
            var interrupted = false
            try {
                save(pages)
                CacheService.during(context) {
                    val monitor = launch { watchScheduling() }
                    try {
                        coroutineScope {
                            for (page in pages) {
                                ensureActive()
                                val ready = CompletableDeferred<Unit>()
                                launch { process(page, ready) }
                                // 转换拿到独占位才启动下一项，失败也要放行。
                                ready.await()
                            }
                        }
                    } finally {
                        monitor.cancel()
                    }
                }
            } catch (e: CancellationException) {
                result = "已取消"
                throw e
            } catch (e: Exception) {
                interrupted = true
                result = "任务中断，请重新打开"
                Diag.log("Cache", "batch interrupted ${e.javaClass.simpleName}")
            } finally {
                if (!interrupted) {
                    withContext(NonCancellable) {
                        runCatching { save(emptyList()) }.onFailure { Diag.log("Cache", "batch clear failed") }
                    }
                }
                val final = checkNotNull(state.value).copy(download = null, conversion = null, result = result)
                state.value = final
                Diag.log("Cache", "batch $result done=${final.done} failed=${final.failed.size}")
            }
        }
    }

    private suspend fun watchScheduling() {
        var last = SystemClock.elapsedRealtime()
        while (currentCoroutineContext().isActive) {
            delay(10_000)
            val now = SystemClock.elapsedRealtime()
            if (now - last > 30_000) {
                Diag.log("Cache", "batch scheduling gapMs=${now - last}")
                state.update { it?.copy(stalled = true) }
                break
            }
            last = now
        }
    }

    private suspend fun process(page: UpgradePage, ready: CompletableDeferred<Unit>) {
        val start = SystemClock.elapsedRealtime()
        val timer = com.wonderlandkid.biliaudio.ui.CacheStageTimer()
        var last = 0L
        var lastBytes = 0L
        var sample = start
        var speed: Double? = null
        var converting = false
        var failed = false
        try {
            val saved = cache.cache(page.album, emptyList(), CacheQuality.LOSSLESS, page.original) { progress ->
                val now = SystemClock.elapsedRealtime()
                val transition = progress.converting && !converting
                val total = progress.total?.takeIf { it > 0 }
                val complete = total != null && progress.completed >= total
                if (!transition && !complete && now - last < 200) return@cache
                last = now
                if (transition) {
                    converting = true
                    Diag.log("Cache", "batch cid=${page.album.cid} beforeConvertMs=${now - start}")
                }
                if (!converting && now - sample >= 1000) {
                    speed = ((progress.completed - lastBytes).coerceAtLeast(0)) / (now - sample) / 1000.0
                    sample = now
                    lastBytes = progress.completed
                }
                val seconds = timer.remainingSeconds(progress, now)
                val fraction = total?.let { (progress.completed.toFloat() / it).coerceIn(0f, 1f) }
                state.update { previous ->
                    val batch = checkNotNull(previous)
                    if (converting) batch.copy(
                        download = batch.download?.takeUnless { it.page == page },
                        conversion = UpgradeStage(page, fraction, seconds = seconds),
                    ) else if (!page.original.isHiRes) batch.copy(download = UpgradeStage(page, fraction, speed, complete, seconds))
                    else batch
                }
                if (transition) ready.complete(Unit)
            }.single()
            check(saved.audioQualityId == STANDARD_FLAC_ID)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
            Diag.log("Cache", "batch cid=${page.album.cid} failed ${e.javaClass.simpleName}")
        } finally {
            ready.complete(Unit)
        }
        state.update { previous ->
            val batch = checkNotNull(previous)
            batch.copy(done = batch.done + 1,
                failed = if (failed) batch.failed + page else batch.failed,
                download = batch.download?.takeUnless { it.page == page },
                conversion = batch.conversion?.takeUnless { it.page == page })
        }
    }
}
