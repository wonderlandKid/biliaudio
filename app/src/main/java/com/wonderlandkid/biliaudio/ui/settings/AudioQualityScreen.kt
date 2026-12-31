package com.wonderlandkid.biliaudio.ui.settings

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
internal fun CacheQualityOptions(selected: CacheQuality, durationMs: Long = 0, onSelect: (CacheQuality) -> Unit) {
    CacheQuality.entries.forEach { quality ->
        val (icon, detail, kbps) = when (quality) {
            CacheQuality.FOLLOW -> Triple(Icons.Rounded.Sync, "保留已有缓存，只补缺失部分", 0)
            CacheQuality.AAC -> Triple(Icons.Rounded.Headphones, "AAC", 192)
            CacheQuality.LOSSLESS -> Triple(Icons.Rounded.GraphicEq, "FLAC 16 bit · 最高 48 kHz", 900)
            CacheQuality.HI_RES -> Triple(Icons.Rounded.HighQuality, "FLAC · 保留原始规格", 3000)
        }
        val estimate = when {
            kbps == 0 -> ""
            durationMs <= 0 -> " · 约 ${kbps * 45 / 100} MB/小时"
            else -> " · 约 ${(durationMs * kbps / 8000000).coerceAtLeast(1)} MB"
        }
        BiliOptionRow(quality.label, icon, detail + estimate, selected = selected == quality,
            onClick = { onSelect(quality) })
    }
}
