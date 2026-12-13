package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import com.wonderlandkid.biliaudio.data.lyrics.LyricsSourcePreferences

/** 复用原播放页的 `lyrics_source` 偏好文件，升级后无需迁移。 */
class LyricsSourcePreferencesImpl(context: Context) : LyricsSourcePreferences {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun preference(trackUid: String): Boolean? =
        if (prefs.contains(trackUid)) prefs.getBoolean(trackUid, false) else null

    override fun setPrefersOnline(trackUid: String, prefersOnline: Boolean) {
        prefs.edit().putBoolean(trackUid, prefersOnline).apply()
    }

    override fun candidateId(trackUid: String): Long? =
        prefs.getLong("online:$trackUid", 0L).takeUnless { it == 0L }

    override fun setCandidateId(trackUid: String, id: Long) {
        prefs.edit().putLong("online:$trackUid", id).apply()
    }

    private companion object {
        const val PREFS_NAME = "lyrics_source"
    }
}
