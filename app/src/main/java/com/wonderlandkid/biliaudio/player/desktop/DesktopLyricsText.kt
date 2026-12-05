package com.wonderlandkid.biliaudio.player.desktop

import com.wonderlandkid.biliaudio.data.lyrics.lyricMainText
import com.wonderlandkid.biliaudio.data.lyrics.preferredTranslation
import com.wonderlandkid.biliaudio.data.model.LyricItem

/** 桌面歌词当前行：主行必有，译文缺失时为 null，窗口据此收起第二行。 */
internal data class DesktopLyricsContent(
    val main: String,
    val translation: String?,
)

/**
 * 从当前歌词行提取主行与译文。主行沿用播放页的取词方式；
 * 空白行返回 null，和单语桌面歌词的隐藏条件保持一致。
 */
internal fun desktopLyricsContent(item: LyricItem): DesktopLyricsContent? {
    val main = item.lyricMainText().trim()
    if (main.isEmpty()) return null
    val translation = item.preferredTranslation()?.trim()?.takeIf { it.isNotEmpty() }
    return DesktopLyricsContent(main = main, translation = translation)
}
