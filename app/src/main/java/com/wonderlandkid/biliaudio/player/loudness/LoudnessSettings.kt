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
    val local: Boolean = true,
    val cache: Boolean = true,
    val chargingOnly: Boolean = false,
    val pausePlaying: Boolean = false,
    val fallbackTrack: Boolean = false,
    val maxBoost: Int = 12,
    val peakLimit: Int = -1,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit().putBoolean("enabled", enabled).putInt("target", target)
            .putString("album", album.name).putString("playlist", playlist.name).putString("other", other.name)
            .putBoolean("auto", auto).putBoolean("online", online)
            .putBoolean("local", local).putBoolean("cache", cache)
            .putBoolean("chargingOnly", chargingOnly).putBoolean("pausePlaying", pausePlaying)
            .putBoolean("fallbackTrack", fallbackTrack)
            .putInt("maxBoost", maxBoost).putInt("peakLimit", peakLimit).apply()
    }

    companion object {
        fun read(prefs: SharedPreferences) = Options(
            enabled = prefs.getBoolean("enabled", true),
            target = prefs.getInt("target", -16).coerceIn(-23, -12),
            album = prefs.mode("album") ?: Mode.GROUP,
            playlist = prefs.mode("playlist") ?: Mode.TRACK,
            other = prefs.mode("other") ?: Mode.TRACK,
            auto = prefs.getBoolean("auto", true),
            online = prefs.getBoolean("online", true),
            local = prefs.getBoolean("local", true),
            cache = prefs.getBoolean("cache", true),
            chargingOnly = prefs.getBoolean("chargingOnly", false),
            pausePlaying = prefs.getBoolean("pausePlaying", false),
            fallbackTrack = prefs.getBoolean("fallbackTrack", false),
            maxBoost = prefs.getInt("maxBoost", 12).coerceIn(0, 12),
            peakLimit = prefs.getInt("peakLimit", -1).coerceIn(-3, -1),
        )
    }
}

internal fun SharedPreferences.mode(key: String) = Mode.entries.firstOrNull { it.name == getString(key, null) }
