package com.wonderlandkid.biliaudio.ui.album

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.impl.AudioCacheLogic
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.data.model.HI_RES_AUDIO_ID
import com.wonderlandkid.biliaudio.data.repository.AudioOffer
import com.wonderlandkid.biliaudio.ui.availability
import com.wonderlandkid.biliaudio.ui.HiResAvailability
import com.wonderlandkid.biliaudio.ui.components.BiliBottomSheet
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.probeHiRes
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.settings.CacheQualityOptions
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.delay

@Composable
internal fun AlbumCacheSheet(
    state: AlbumDetailUiState, onStart: (CacheQuality) -> Unit, onRemove: () -> Unit, close: () -> Unit,
) {
    val album = state.album ?: return
    val context = LocalContext.current
    val cache = state.cachedAudio
    val settings = rememberAppContainer().settingsRepository
    var target by rememberSaveable(album.id) { mutableStateOf(settings.settings.value.cacheQuality) }
    val full = cache.hasAny && cache.cachedPageCount == state.cacheTotalPages
    val matches = cache.qualityIds.all(target::accepts)
    val local = full && !matches && target == CacheQuality.LOSSLESS && cache.qualityIds.all {
        it == HI_RES_AUDIO_ID || target.accepts(it)
    }
    val action = when {
        full && matches -> "已缓存"
        local -> "在本机转换"
        !cache.hasAny -> "缓存整张专辑"
        matches -> "补齐缓存"
        else -> "替换缓存"
    }
    BiliBottomSheet(close) {
        val (status, offers) = rememberOffers(state)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = Spacing.lg)) {
            Row(Modifier.padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                CoverImage(album.coverLocalPath ?: album.coverUrl, Modifier.size(56.dp))
                Column {
                    Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val size = Formatter.formatShortFileSize(context, cache.bytes)
                    Text(if (!cache.hasAny) "尚未缓存" else
                        "${cache.audioQualityLabel ?: "已缓存"} · $size · ${cache.cachedPageCount}/${state.cacheTotalPages} P",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(Spacing.md))
            CacheQualityOptions(target, album.durationMs, cache.takeIf { full }, offers) { target = it }
            Column(Modifier.padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                val hint = if (full && matches) null else when (target) {
                    CacheQuality.LOSSLESS -> if (local) "从已有 Hi-Res 转换，完成后替换原文件。"
                        else "先下载 Hi-Res 再转换，节省存储，不节省流量。无 Hi-Res 时保留已有缓存，缺失部分使用 AAC。"
                    CacheQuality.HI_RES -> "无 Hi-Res 时保留已有缓存，缺失部分使用 AAC。"
                    else -> null
                }
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ close(); onStart(target) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !(full && matches)) {
                    Text(action)
                }
                if (cache.hasAny) TextButton({ close(); onRemove() }, Modifier.fillMaxWidth()) {
                    Text("删除缓存", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun rememberOffers(state: AlbumDetailUiState): Pair<String, List<AudioOffer>> {
    val album = requireNotNull(state.album)
    val resolver = rememberAppContainer().streamResolver
    val pages = remember(album, state.tracks) { AudioCacheLogic.targetPages(album.cid, album.page, state.tracks) }
    val current = state.tracks.find { it.id == state.playback.currentTrackId }?.sourceCid
    val results = remember(album, pages) { mutableStateMapOf<Long, AudioOffer?>() }
    LaunchedEffect(album, pages) {
        for (page in pages.sortedByDescending { it.cid == current }) {
            results[page.cid] = resolver.probeHiRes(album.copy(cid = page.cid, page = page.page))
            if (results[page.cid] == null) break
            delay(250)
        }
    }
    val focus = pages.find { it.cid == current } ?: pages.firstOrNull() ?: return "" to emptyList()
    val pending = if (null in results.values) HiResAvailability.UNKNOWN else HiResAvailability.CHECKING
    val status = (results[focus.cid]?.availability ?: pending).label
    val label = if (pages.size == 1) status else {
        val verified = results.values.count { it != null }
        val available = results.values.count { it?.hasHiRes == true }
        "P${focus.page} $status · 已确认 $verified/${pages.size} P，$available P 可用"
    }
    return label to if (results.size == pages.size && null !in results.values) results.values.filterNotNull() else emptyList()
}
