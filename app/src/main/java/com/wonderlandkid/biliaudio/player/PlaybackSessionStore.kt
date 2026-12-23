package com.wonderlandkid.biliaudio.player

import android.content.Context
import android.content.SharedPreferences
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 仅用于迁移旧版本的单专辑记录。
 */
@Serializable
internal data class PlaybackSession(
    val albumId: Long,
    val trackId: Long,
    /** 曲目在专辑内的起始 ms，曲目 id 变化（重新分割）时作为兜底匹配。 */
    val trackStartMs: Long,
    /** 曲目序号（再兜底）。 */
    val trackIndex: Int,
    val positionMs: Long,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val savedAtEpochMs: Long = 0L,
)

internal class PlaybackSessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }


    fun load(): PlaybackSession? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching { json.decodeFromString<PlaybackSession>(raw) }
            .onFailure {
                Diag.log("Play", "session load FAILED (dropped): ${it.javaClass.simpleName}: ${it.message}")
                prefs.edit().remove(KEY_SESSION).apply()
            }
            .getOrNull()
    }

    fun clear() {
        runCatching { prefs.edit().remove(KEY_SESSION).apply() }
    }

    private companion object {
        const val PREFS_NAME = "biliaudio_playback_session"
        const val KEY_SESSION = "last_session_v1"
    }
}
