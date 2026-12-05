package com.wonderlandkid.biliaudio.player.desktop

/** 系统媒体卡片上的桌面歌词按钮动作。 */
internal enum class DesktopLyricsMediaAction {
    ENABLE,
    LOCK,
    DISABLE,
    OPEN_SETTINGS,
}

/**
 * 媒体卡片按钮动作：授权缺失时不在后台发起授权，而是转到应用设置。
 *
 * 已授权时按关闭、开启、锁定的顺序循环。
 */
internal fun desktopLyricsMediaAction(
    enabled: Boolean,
    locked: Boolean,
    permissionGranted: Boolean,
): DesktopLyricsMediaAction = when {
    !permissionGranted -> DesktopLyricsMediaAction.OPEN_SETTINGS
    !enabled -> DesktopLyricsMediaAction.ENABLE
    locked -> DesktopLyricsMediaAction.DISABLE
    else -> DesktopLyricsMediaAction.LOCK
}

internal fun desktopLyricsMediaLabel(action: DesktopLyricsMediaAction): String = when (action) {
    DesktopLyricsMediaAction.ENABLE -> "开启桌面歌词"
    DesktopLyricsMediaAction.DISABLE -> "关闭桌面歌词"
    DesktopLyricsMediaAction.LOCK -> "锁定桌面歌词"
    DesktopLyricsMediaAction.OPEN_SETTINGS -> "桌面歌词设置"
}

/**
 * 自定义桌面歌词动作只对系统媒体通知控制器/系统 UI 开放；
 * 普通第三方 MediaController 连接时不会拿到该 SessionCommand。
 */
internal fun isDesktopLyricsControllerAllowed(
    packageName: String,
    isMediaNotificationController: Boolean,
): Boolean = isMediaNotificationController ||
    packageName == "com.android.systemui" ||
    packageName == "android"

/** 桌面歌词与悬浮窗从 Android 8.0（API 26）起支持；媒体卡片按钮遵守同一门槛。 */
internal fun desktopLyricsMediaSupported(sdkInt: Int): Boolean = sdkInt >= 26
