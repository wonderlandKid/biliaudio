package com.wonderlandkid.biliaudio.data.lyrics

/**
 * 每首曲目的歌词来源偏好（设备本地）：true = 优先在线歌词，false = 优先本地导入。
 *
 * 与歌词快照分开放置，历史数据仍用原 `lyrics_source` SharedPreferences；见 docs/LYRICS.md。
 */
interface LyricsSourcePreferences {
    /** null = 该键从未设置；用于区分「显式本地」与「继承历史键」。 */
    fun preference(trackUid: String): Boolean?
    fun prefersOnline(trackUid: String): Boolean = preference(trackUid) ?: false
    fun setPrefersOnline(trackUid: String, prefersOnline: Boolean)
    fun candidateId(trackUid: String): Long?
    fun setCandidateId(trackUid: String, id: Long)
}
