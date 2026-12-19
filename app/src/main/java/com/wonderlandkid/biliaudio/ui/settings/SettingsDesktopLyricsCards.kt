package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsAppearance
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout

internal class DesktopLyricsSectionActions(
    val onToggleEnabled: () -> Unit,
    val onRequestPermission: () -> Unit,
    val onLockChange: (Boolean) -> Unit,
    val onResetPosition: () -> Unit,
    val onBackgroundChange: (Boolean) -> Unit,
    val onFixedBackgroundWidthChange: (Boolean) -> Unit,
    val onBackgroundCoversTranslationChange: (Boolean) -> Unit,
)

internal fun LazyListScope.settingsDesktopLyricsSection(
    enabled: Boolean,
    locked: Boolean,
    appearance: DesktopLyricsAppearance,
    permissionGranted: Boolean,
    awaitingPermission: Boolean,
    actions: DesktopLyricsSectionActions,
) {
    item(key = "desktop_lyrics_title", contentType = "section_title") {
        SettingsPadded { BiliGroupSectionTitle("桌面歌词") }
    }
    item(key = "desktop_lyrics", contentType = "desktop_lyrics") {
        SettingsPadded {
            DesktopLyricsCard(
                enabled = enabled,
                permissionGranted = permissionGranted,
                awaitingPermission = awaitingPermission,
                onToggle = actions.onToggleEnabled,
                onRequestPermission = actions.onRequestPermission,
                appearance = appearance,
                onBackgroundChange = actions.onBackgroundChange,
                onFixedBackgroundWidthChange = actions.onFixedBackgroundWidthChange,
                onBackgroundCoversTranslationChange = actions.onBackgroundCoversTranslationChange,
            )
        }
    }
    if (enabled) {
        item(key = "desktop_lyrics_options", contentType = "desktop_lyrics_options") {
            SettingsPadded {
                DesktopLyricsOptionsCard(
                    locked = locked,
                    onLockChange = actions.onLockChange,
                    onResetPosition = actions.onResetPosition,
                )
            }
        }
    }
}

/**
 * 桌面歌词开关：开启前确认悬浮窗授权；从系统设置返回或恢复时重新读取实际授权。
 * 只在 API 26+ 展示（窗口类型从 O 开始才可用）。
 */
@Composable
internal fun DesktopLyricsCard(
    enabled: Boolean,
    permissionGranted: Boolean,
    awaitingPermission: Boolean,
    onToggle: () -> Unit,
    onRequestPermission: () -> Unit,
    appearance: DesktopLyricsAppearance,
    onBackgroundChange: (Boolean) -> Unit,
    onFixedBackgroundWidthChange: (Boolean) -> Unit,
    onBackgroundCoversTranslationChange: (Boolean) -> Unit,
) {
    val rowClick: () -> Unit = {
        when {
            awaitingPermission -> Unit
            enabled && !permissionGranted -> onRequestPermission()
            else -> onToggle()
        }
    }
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "桌面歌词",
            subtitle = when {
                awaitingPermission -> "正在等待系统悬浮窗授权…"
                enabled && !permissionGranted -> "悬浮窗权限不可用，点此重新授权"
                enabled -> "播放时在桌面显示当前歌词，回到应用自动隐藏"
                else -> "默认关闭；开启需授予「显示在其他应用上层」权限"
            },
            onClick = rowClick,
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        when {
                            awaitingPermission -> Unit
                            !checked -> onToggle()
                            permissionGranted -> onToggle()
                            else -> onRequestPermission()
                        }
                    },
                )
            },
        )
        BiliGroupItem(
            title = "黑色背景遮罩",
            subtitle = "提高桌面歌词在浅色背景上的对比度",
            onClick = { onBackgroundChange(!appearance.backgroundEnabled) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(checked = appearance.backgroundEnabled, onCheckedChange = onBackgroundChange)
            },
        )
        BiliGroupItem(
            title = "固定遮罩宽度",
            subtitle = if (appearance.fixedBackgroundWidth) {
                "保持调色盘滑杆设定的宽度"
            } else {
                "随歌词长度收缩，可在调色盘调整宽度上限"
            },
            enabled = appearance.backgroundEnabled,
            onClick = { onFixedBackgroundWidthChange(!appearance.fixedBackgroundWidth) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = appearance.fixedBackgroundWidth,
                    onCheckedChange = onFixedBackgroundWidthChange,
                    enabled = appearance.backgroundEnabled,
                )
            },
        )
        BiliGroupItem(
            title = "遮罩覆盖译文",
            subtitle = if (appearance.backgroundCoversTranslation) "同时覆盖主歌词与译文" else "只覆盖主歌词",
            enabled = appearance.backgroundEnabled,
            onClick = { onBackgroundCoversTranslationChange(!appearance.backgroundCoversTranslation) },
            leading = {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = appearance.backgroundCoversTranslation,
                    onCheckedChange = onBackgroundCoversTranslationChange,
                    enabled = appearance.backgroundEnabled,
                )
            },
        )
    }
}

/** 桌面歌词锁定/恢复位置（只在总开关开启时出现）。 */
@Composable
internal fun DesktopLyricsOptionsCard(
    locked: Boolean,
    onLockChange: (Boolean) -> Unit,
    onResetPosition: () -> Unit,
) {
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = "锁定位置",
            subtitle = if (locked) {
                "已锁定：触摸穿透到下方应用，在设置里解锁"
            } else {
                "拖动歌词调整位置；锁定后点击可穿透到下方应用"
            },
            onClick = { onLockChange(!locked) },
            leading = {
                Icon(
                    imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
            trailing = {
                Switch(
                    checked = locked,
                    onCheckedChange = onLockChange,
                )
            },
        )
        BiliGroupItem(
            title = "恢复默认位置",
            subtitle = "回到屏幕底部中央",
            onClick = onResetPosition,
            leading = {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BiliLayout.leadingIconSize),
                )
            },
        )
    }
}
