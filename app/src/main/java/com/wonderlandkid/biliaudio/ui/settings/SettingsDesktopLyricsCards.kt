package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.desktop.DesktopLyricsAppearance
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.components.BiliOptionRow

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
        BiliOptionRow(
            title = "桌面歌词",
            subtitle = when {
                awaitingPermission -> "正在等待系统悬浮窗授权…"
                enabled && !permissionGranted -> "悬浮窗权限不可用，点此重新授权"
                enabled -> "播放时显示，回到应用自动隐藏"
                permissionGranted -> "开启后在其他应用上方显示歌词"
                else -> "开启需允许「显示在其他应用上层」"
            },
            onClick = rowClick,
            icon = Icons.Rounded.Lyrics,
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
        BiliOptionRow(
            title = "黑色背景遮罩",
            subtitle = "让浅色背景上的歌词更清晰",
            onClick = { onBackgroundChange(!appearance.backgroundEnabled) },
            icon = Icons.Rounded.Layers,
            trailing = {
                Switch(checked = appearance.backgroundEnabled, onCheckedChange = onBackgroundChange)
            },
        )
        BiliOptionRow(
            title = "固定遮罩宽度",
            subtitle = if (appearance.fixedBackgroundWidth) {
                "保持调色盘滑杆设定的宽度"
            } else {
                "随歌词长度收缩，可在调色盘调整宽度上限"
            },
            enabled = appearance.backgroundEnabled,
            onClick = { onFixedBackgroundWidthChange(!appearance.fixedBackgroundWidth) },
            icon = Icons.Rounded.AspectRatio,
            trailing = {
                Switch(
                    checked = appearance.fixedBackgroundWidth,
                    onCheckedChange = onFixedBackgroundWidthChange,
                    enabled = appearance.backgroundEnabled,
                )
            },
        )
        BiliOptionRow(
            title = "遮罩覆盖译文",
            subtitle = if (appearance.backgroundCoversTranslation) "同时覆盖主歌词与译文" else "只覆盖主歌词",
            enabled = appearance.backgroundEnabled,
            onClick = { onBackgroundCoversTranslationChange(!appearance.backgroundCoversTranslation) },
            icon = Icons.Rounded.Translate,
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
        BiliOptionRow(
            title = "锁定位置",
            subtitle = if (locked) {
                "触摸会穿透歌词，关闭此项可解锁"
            } else {
                "可拖动歌词，锁定后触摸会穿透"
            },
            onClick = { onLockChange(!locked) },
            icon = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
            trailing = {
                Switch(
                    checked = locked,
                    onCheckedChange = onLockChange,
                )
            },
        )
        BiliOptionRow(
            title = "恢复默认位置",
            subtitle = "回到屏幕底部中央",
            onClick = onResetPosition,
            icon = Icons.Rounded.RestartAlt,
        )
    }
}
