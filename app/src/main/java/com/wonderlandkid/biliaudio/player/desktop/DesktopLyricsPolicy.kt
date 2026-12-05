package com.wonderlandkid.biliaudio.player.desktop

/**
 * 桌面歌词是否应显示的唯一判定（纯函数，便于覆盖 CP1 条件表）。
 *
 * 暂停只在「同一曲目窗口已经显示」时保留；切歌、前台、锁屏、停止、播完或失败都会先清理，
 * 等恢复播放后重新显示。
 */
internal data class DesktopLyricsDisplayInput(
    val enabled: Boolean,
    val permissionGranted: Boolean,
    val appInForeground: Boolean,
    val screenInteractive: Boolean,
    val keyguardLocked: Boolean,
    val trackId: Long?,
    val isPlaying: Boolean,
    val playbackStopped: Boolean,
    val playbackEnded: Boolean,
    val playbackFailed: Boolean,
    val lyricTrackId: Long?,
    val hasLine: Boolean,
    val windowShowing: Boolean,
    val windowTrackId: Long?,
) {
    val eligible: Boolean
        get() = enabled &&
            permissionGranted &&
            !appInForeground &&
            screenInteractive &&
            !keyguardLocked &&
            trackId != null &&
            !playbackStopped &&
            !playbackEnded &&
            !playbackFailed

    val hasCurrentLyrics: Boolean
        get() = hasLine && trackId != null && lyricTrackId == trackId

    val shouldShow: Boolean
        get() = eligible && hasCurrentLyrics &&
            (isPlaying || (windowShowing && windowTrackId == trackId))
}
