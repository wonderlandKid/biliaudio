package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.Track

/**
 * 本曲歌词快照键：优先 `Track.uid`；历史空 UID 曲目用 `track:<id>`，
 * 让播放、单曲导入、专辑批量导入和自动匹配落到同一行，且同专辑不同曲目互不覆盖。
 */
internal fun Track.lyricsOwnKey(): String = uid.ifBlank {
    if (id > 0L) "track:$id" else "album:$albumId"
}

/** 旧版本空 UID 曲目的共享键；只用于兼容用户既有本地/手动歌词。 */
internal fun Track.lyricsLegacyKey(): String? = uid.ifBlank { "album:$albumId" }
