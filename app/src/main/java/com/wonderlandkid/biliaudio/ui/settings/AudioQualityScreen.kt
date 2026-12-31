package com.wonderlandkid.biliaudio.ui.settings

import android.text.format.Formatter
import androidx.compose.ui.platform.LocalContext
import com.wonderlandkid.biliaudio.data.repository.AudioOffer
import com.wonderlandkid.biliaudio.data.repository.CachedAlbumAudio
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.ui.components.BiliOptionRow
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
internal fun AudioQualityScreen(onBack: () -> Unit) {
    val app = rememberAppContainer()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle()
    BiliDetailScaffold(onBack, title = "音质与播放来源") { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            AudioQualityCard(settings.audioQuality) { quality ->
                app.appScope.launch { app.settingsRepository.setAudioQuality(quality) }
            }
            SettingsOptionsCard(Icons.Rounded.FileDownload, "离线缓存", "只影响下次缓存，专辑页可单独选择") {
                CacheQualityOptions(settings.cacheQuality) { quality ->
                    app.appScope.launch { app.settingsRepository.setCacheQuality(quality) }
                }
            }
            PlaybackSourceCard()
        }
    }
}

@Composable
internal fun CacheQualityOptions(
    selected: CacheQuality, durationMs: Long = 0, full: CachedAlbumAudio? = null,
    offers: List<AudioOffer> = emptyList(), onSelect: (CacheQuality) -> Unit,
) {
    val context = LocalContext.current
    CacheQuality.entries.forEach { quality ->
        val (icon, detail) = when (quality) {
            CacheQuality.FOLLOW -> Icons.Rounded.Sync to "保留已有缓存，只补缺失部分"
            CacheQuality.AAC -> Icons.Rounded.Headphones to "AAC"
            CacheQuality.LOSSLESS -> Icons.Rounded.GraphicEq to "FLAC 16 bit · 最高 48 kHz"
            CacheQuality.HI_RES -> Icons.Rounded.HighQuality to "FLAC · 保留原始规格"
        }
        val actual = full?.takeIf { it.qualityIds.all(quality::accepts) }
        val estimate = when {
            quality == CacheQuality.FOLLOW -> ""
            actual != null -> " · 已缓存 ${Formatter.formatShortFileSize(context, actual.bytes)}"
            else -> cacheEstimate(quality, durationMs, offers)
        }
        BiliOptionRow(quality.label, icon, detail + estimate, selected = selected == quality,
            onClick = { onSelect(quality) })
    }
}

internal val standardFlacKbps = 650..1250

internal fun cacheEstimate(quality: CacheQuality, durationMs: Long, offers: List<AudioOffer>): String {
    val range = when (quality) {
        CacheQuality.AAC -> 128..256
        CacheQuality.LOSSLESS -> standardFlacKbps
        CacheQuality.HI_RES -> 1400..4600
        CacheQuality.FOLLOW -> return ""
    }
    if (offers.isNotEmpty()) {
        if (quality != CacheQuality.AAC && offers.any { !it.hasHiRes }) return ""
        val sizes = offers.mapNotNull { if (quality == CacheQuality.AAC) it.aacBytes else it.hiResBytes }
        if (quality != CacheQuality.LOSSLESS && sizes.size == offers.size) {
            return " · 约 ${(sizes.sum() / 1_000_000).coerceAtLeast(1)} MB"
        }
    }
    val perHour = durationMs <= 0
    fun mb(kbps: Int) = ((if (perHour) 3_600_000L else durationMs) * kbps / 8_000_000).coerceAtLeast(1)
    return " · 约 ${mb(range.first)}–${mb(range.last)} MB" + if (perHour) "/小时" else ""
}
