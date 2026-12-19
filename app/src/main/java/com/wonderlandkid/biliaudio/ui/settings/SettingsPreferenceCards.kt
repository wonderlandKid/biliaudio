package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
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
}

/** 音质单选。 */
@Composable
internal fun AudioQualityCard(
    selected: AudioQualityPreference,
    onSelect: (AudioQualityPreference) -> Unit,
) {
    BiliGroup {
        BiliGroupHeader(
            icon = Icons.Rounded.GraphicEq,
            title = "音质",
            subtitle = "在线播放和缓存使用的音频档位",
        )
        AudioQualityPreference.entries.forEachIndexed { index, preference ->
            SettingsRadioRow(
                label = preference.label,
                description = qualityDescription(preference),
                selected = preference == selected,
                onClick = { onSelect(preference) },
            )
            if (index != AudioQualityPreference.entries.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

private fun qualityDescription(preference: AudioQualityPreference): String = when (preference) {
    AudioQualityPreference.AUTO -> "优先使用最高可用的普通音质"
    AudioQualityPreference.HI_RES -> "视频和账号支持时使用无损音轨，流量较大"
    AudioQualityPreference.HIGH -> "192K，普通音质中最高，流量较大"
    AudioQualityPreference.MEDIUM -> "132K，音质与流量平衡"
    AudioQualityPreference.LOW -> "64K，流量最小，适合移动网络"
}

/** 深色模式单选：跟随系统 / 浅色 / 深色。 */
@Composable
internal fun DarkThemeCard(
    darkTheme: Boolean?,
    onSelect: (Boolean?) -> Unit,
) {
    val options = listOf(
        Triple("跟随系统", null, "与手机系统的深色模式保持一致"),
        Triple("浅色", false, "始终使用浅色主题"),
        Triple("深色", true, "始终使用深色主题"),
    )
    BiliGroup {
        BiliGroupHeader(
            icon = Icons.Rounded.DarkMode,
            title = "深色模式",
            subtitle = "跟随系统或固定主题",
        )
        options.forEachIndexed { index, option ->
            val (label, value, description) = option
            SettingsRadioRow(
                label = label,
                description = description,
                selected = darkTheme == value,
                onClick = { onSelect(value) },
            )
            if (index != options.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

/** 音质/深色模式共用的单选行：整行可点，标题随选中态切主题色。 */
@Composable
private fun SettingsRadioRow(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xs, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RadioButton(
            selected = selected,
            onClick = onClick,
        )
    }
}
