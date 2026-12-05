package com.wonderlandkid.biliaudio.data.lyrics

/**
 * 每首曲目的歌词来源偏好（设备本地）：true = 优先在线歌词，false = 优先本地导入。
 *
 * 与歌词快照分开放置，历史数据仍用原 `lyrics_source` SharedPreferences；见 docs/LYRICS.md。
 */
interface LyricsSourcePreferences {
    fun prefersOnline(trackUid: String): Boolean
    fun setPrefersOnline(trackUid: String, prefersOnline: Boolean)
    fun clear(trackUid: String)
}
