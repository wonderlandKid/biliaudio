package com.wonderlandkid.biliaudio.player.loudness

import android.content.SharedPreferences

internal enum class Mode(val label: String) { OFF("关闭"), GROUP("整体归一"), TRACK("逐曲归一") }

internal data class Options(
    val enabled: Boolean = true,
    val target: Int = -16,
    val album: Mode = Mode.GROUP,
    val playlist: Mode = Mode.TRACK,
    val other: Mode = Mode.TRACK,
    val auto: Boolean = true,
    val online: Boolean = true,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit().putBoolean("enabled", enabled).putInt("target", target)
            .putString("album", album.name).putString("playlist", playlist.name).putString("other", other.name)
            .putBoolean("auto", auto).putBoolean("online", online).apply()
    }

    companion object {
        fun read(prefs: SharedPreferences) = Options(
            enabled = prefs.getBoolean("enabled", true),
            target = prefs.getInt("target", -16).coerceIn(-18, -14),
            album = prefs.mode("album") ?: Mode.GROUP,
            playlist = prefs.mode("playlist") ?: Mode.TRACK,
            other = prefs.mode("other") ?: Mode.TRACK,
            auto = prefs.getBoolean("auto", true),
            online = prefs.getBoolean("online", true),
        )
    }
}

internal fun SharedPreferences.mode(key: String) = Mode.entries.firstOrNull { it.name == getString(key, null) }
