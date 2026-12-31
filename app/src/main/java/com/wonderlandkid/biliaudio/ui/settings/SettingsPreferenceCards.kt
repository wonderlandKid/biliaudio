package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.ui.components.BiliChoiceButtons
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.components.BiliOptionRow
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal fun LazyListScope.settingsAppearanceSection(
    darkTheme: Boolean?,
    onSelectDarkTheme: (Boolean?) -> Unit,
) {
    item(key = "appearance_title", contentType = "section_title") {
        SettingsPadded { BiliGroupSectionTitle("外观") }
    }
    item(key = "dark_theme", contentType = "dark_theme") {
        SettingsPadded {
            DarkThemeCard(
                darkTheme = darkTheme,
                onSelect = onSelectDarkTheme,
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

@Composable
internal fun SettingsOptionsCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val collapsible = summary != null
    BiliGroup(contentPadding = PaddingValues(vertical = Spacing.sm)) {
        BiliGroupHeader(
            icon = icon,
            modifier = Modifier.then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(horizontal = BiliLayout.groupItemHorizontal),
            title = title,
            subtitle = if (expanded) subtitle ?: summary else summary ?: subtitle,
            trailing = if (!collapsible) null else {
                { Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    if (expanded) "收起" else "展开") }
            },
        )
        if (!collapsible || expanded) content()
    }
}

/** 音质单选。 */
@Composable
internal fun AudioQualityCard(
    selected: AudioQualityPreference,
    onSelect: (AudioQualityPreference) -> Unit,
) {
    SettingsOptionsCard(Icons.Rounded.GraphicEq, "在线播放") {
        AudioQualityPreference.entries.forEach { preference ->
            BiliOptionRow(
                title = preference.label,
                icon = when (preference) {
                    AudioQualityPreference.AUTO -> Icons.Rounded.AutoAwesome
                    AudioQualityPreference.HI_RES -> Icons.Rounded.HighQuality
                    AudioQualityPreference.HIGH -> Icons.Rounded.Headphones
                    AudioQualityPreference.MEDIUM -> Icons.Rounded.Balance
                    AudioQualityPreference.LOW -> Icons.Rounded.DataSaverOn
                },
                subtitle = qualityDescription(preference),
                selected = preference == selected,
                onClick = { onSelect(preference) },
            )
        }
    }
}

private fun qualityDescription(preference: AudioQualityPreference): String = when (preference) {
    AudioQualityPreference.AUTO -> "自动选择最高可用的普通音质"
    AudioQualityPreference.HI_RES -> "视频和账号支持时优先无损，流量较大"
    AudioQualityPreference.HIGH -> "最高普通音质，流量较大"
    AudioQualityPreference.MEDIUM -> "兼顾音质与流量"
    AudioQualityPreference.LOW -> "最省流量，适合移动网络"
}

/** 深色模式单选：跟随系统 / 浅色 / 深色。 */
@Composable
internal fun DarkThemeCard(
    darkTheme: Boolean?,
    onSelect: (Boolean?) -> Unit,
) {
    val modes = listOf(null, false, true)
    SettingsOptionsCard(Icons.Rounded.DarkMode, "深色模式") {
        BiliChoiceButtons(
            labels = listOf("跟随系统", "浅色", "深色"),
            selectedIndex = modes.indexOf(darkTheme),
            onSelect = { onSelect(modes[it]) },
            modifier = Modifier.padding(horizontal = BiliLayout.groupItemHorizontal, vertical = Spacing.xs),
        )
    }
}
