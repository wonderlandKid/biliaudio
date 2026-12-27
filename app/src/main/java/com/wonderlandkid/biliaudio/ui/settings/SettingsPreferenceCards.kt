package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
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
}

@Composable
internal fun SettingsOptionsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    BiliGroup(contentPadding = PaddingValues(vertical = Spacing.sm)) {
        BiliGroupHeader(
            icon = icon,
            modifier = Modifier.padding(horizontal = BiliLayout.groupItemHorizontal),
            title = title,
            subtitle = subtitle,
        )
        content()
    }
}

/** 音质单选。 */
@Composable
internal fun AudioQualityCard(
    selected: AudioQualityPreference,
    onSelect: (AudioQualityPreference) -> Unit,
) {
    SettingsOptionsCard(Icons.Rounded.GraphicEq, "音质", "在线播放和缓存使用的音频档位") {
        AudioQualityPreference.entries.forEachIndexed { index, preference ->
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
    SettingsOptionsCard(Icons.Rounded.DarkMode, "深色模式", "跟随系统或固定主题") {
        options.forEachIndexed { index, option ->
            val (label, value, description) = option
            BiliOptionRow(
                title = label,
                icon = when (value) {
                    null -> Icons.Rounded.BrightnessAuto
                    false -> Icons.Rounded.LightMode
                    true -> Icons.Rounded.DarkMode
                },
                subtitle = description,
                selected = darkTheme == value,
                onClick = { onSelect(value) },
            )
            if (index != options.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}
