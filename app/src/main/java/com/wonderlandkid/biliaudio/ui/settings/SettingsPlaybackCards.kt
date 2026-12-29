package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.player.PlaybackSourcePreference
import com.wonderlandkid.biliaudio.player.spectrum.MiniStyle
import com.wonderlandkid.biliaudio.player.spectrum.SeekStyle
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.components.BiliOptionRow
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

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
    item(key = "mini_progress", contentType = "mini_progress") {
        SettingsPadded { MiniProgressCard() }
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
        BiliOptionRow(
            title = "在线播放优先",
            subtitle = if (preferOnline) "优先联网，失败时尝试本地缓存"
            else "有本地缓存时优先使用",
            onClick = toggle,
            icon = Icons.Rounded.CloudQueue,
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
    fun option(style: SeekStyle) = when (style) {
        SeekStyle.LOUDNESS -> Triple(Icons.Rounded.BarChart, "整曲响度", "本地和已缓存歌曲显示实际响度，其余使用装饰波形")
        SeekStyle.LIVE -> Triple(Icons.Rounded.GraphicEq, "实时频谱", "从低频到高频，随音乐起伏")
        SeekStyle.WAVE -> Triple(Icons.Rounded.Waves, "波浪进度条", "已播放部分呈波浪，暂停时变直")
    }
    SettingsOptionsCard(Icons.Rounded.LinearScale, "播放进度条", "均可点按或拖动跳转", summary = option(selected).second) {
        SeekStyle.entries.forEach { style ->
            val (icon, label, description) = option(style)
            BiliOptionRow(
                title = label,
                icon = icon,
                subtitle = description,
                onClick = { visualization.setStyle(style) },
                selected = style == selected,
            )
        }
    }
}

@Composable
private fun MiniProgressCard() {
    val visualization = rememberAppContainer().seekVisualization
    val selected by visualization.miniStyle.collectAsStateWithLifecycle()
    fun label(style: MiniStyle) = when (style) {
        MiniStyle.FILL -> "主题色浸染"
        MiniStyle.BOTH -> "双向轮廓"
        MiniStyle.COVER -> "封面环绕"
        MiniStyle.LIQUID -> "液态玻璃浸染"
        MiniStyle.LINE -> "底部细线"
        MiniStyle.NONE -> "无"
    }
    SettingsOptionsCard(Icons.Rounded.PictureInPicture, "迷你条进度", summary = label(selected)) {
        MiniStyle.entries.forEach { style ->
            BiliOptionRow(label(style), Icons.Rounded.GraphicEq, selected = selected == style,
                onClick = { visualization.setMiniStyle(style) })
        }
    }
}
