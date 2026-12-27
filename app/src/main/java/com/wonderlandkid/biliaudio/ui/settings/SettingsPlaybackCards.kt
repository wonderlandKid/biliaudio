package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import com.wonderlandkid.biliaudio.player.spectrum.SeekStyle
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout

internal fun LazyListScope.settingsPlaybackSection(
    audioQuality: AudioQualityPreference,
    firstScreenEntrance: MutableSet<Int>,
    onSelectAudioQuality: (AudioQualityPreference) -> Unit,
    onOpenLoudness: () -> Unit,
) {
    item(key = "playback_title", contentType = "section_title") {
        SettingsPadded(
            entranceOrder = rememberFirstScreenEntranceOrder(0, firstScreenEntrance),
        ) { BiliGroupSectionTitle("播放") }
    }
    item(key = "audio_quality", contentType = "audio_quality") {
        SettingsPadded(
            entranceOrder = rememberFirstScreenEntranceOrder(1, firstScreenEntrance),
        ) {
            AudioQualityCard(
                selected = audioQuality,
                onSelect = onSelectAudioQuality,
            )
        }
    }
    item(key = "playback_source", contentType = "playback_source") {
        SettingsPadded(
            entranceOrder = rememberFirstScreenEntranceOrder(2, firstScreenEntrance),
        ) {
            PlaybackSourceCard()
        }
    }
    item(key = "loudness", contentType = "loudness") {
        SettingsPadded(
            entranceOrder = rememberFirstScreenEntranceOrder(3, firstScreenEntrance),
        ) {
            SettingsNavigationCard(
                icon = Icons.Rounded.GraphicEq,
                title = "响度管理",
                subtitle = "播放策略、响度资料库与分析任务",
                onClick = onOpenLoudness,
            )
        }
    }
    item(key = "seek_visualization", contentType = "seek_visualization") {
        SettingsPadded { SeekVisualizationCard() }
    }
    item(key = "album_relay", contentType = "album_relay") {
        val settings by rememberAppContainer().playbackEngine.relay.settings.collectAsStateWithLifecycle()
        var open by remember { mutableStateOf(false) }
        SettingsPadded {
            SettingsNavigationCard(icon = Icons.AutoMirrored.Rounded.QueueMusic, title = "专辑接力",
                subtitle = settings.mode.label, onClick = { open = true })
        }
        if (open) AlbumRelaySheet { open = false }
    }
}

/** 在线播放优先开关：读取/写入本地持久化偏好。 */
@Composable
internal fun PlaybackSourceCard() {
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        val context = LocalContext.current
        var preferOnline by remember(context) {
            mutableStateOf(PlaybackSourcePreference.isOnlineFirst(context))
        }
        val toggle = {
            val next = !preferOnline
            PlaybackSourcePreference.setOnlineFirst(context, next)
            preferOnline = next
        }
        BiliGroupItem(
            title = "在线播放优先",
            subtitle = if (preferOnline) "优先联网，失败时尝试本地缓存"
            else "有本地缓存时优先使用",
            onClick = toggle,
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = preferOnline,
                    onCheckedChange = { toggle() },
                )
            },
        )
    }
}

/** 播放进度条样式单选：整曲响度 / 实时频谱 / 波浪轨道。 */
@Composable
internal fun SeekVisualizationCard() {
    val visualization = rememberAppContainer().seekVisualization
    val selected by visualization.style.collectAsStateWithLifecycle()
    BiliGroup {
        BiliGroupHeader(
            icon = Icons.Rounded.GraphicEq,
            title = "播放进度条",
            subtitle = "均可点按或拖动跳转",
        )
        SeekStyle.entries.forEach { style ->
            val (label, description) = when (style) {
                SeekStyle.LOUDNESS -> "整曲响度" to "按时间显示本地和已缓存歌曲的响度，未缓存时显示装饰波形"
                SeekStyle.LIVE -> "实时频谱" to "随当前声音变化，从低频到高频排列"
                SeekStyle.WAVE -> "波浪进度条" to "已播放部分随播放起伏，暂停时变为直线"
            }
            BiliGroupItem(
                title = label,
                subtitle = description,
                onClick = { visualization.setStyle(style) },
                trailing = { RadioButton(selected = style == selected, onClick = null) },
            )
        }
    }
}
