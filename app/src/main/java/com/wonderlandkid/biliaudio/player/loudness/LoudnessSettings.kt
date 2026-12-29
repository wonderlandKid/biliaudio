package com.wonderlandkid.biliaudio.player.loudness

import android.content.SharedPreferences

internal enum class Mode(val label: String) { SMART("智能归一"), OFF("关闭"), GROUP("整体归一"), TRACK("逐曲归一") }

internal data class Options(
    val enabled: Boolean = true,
    val target: Int = -16,
    val album: Mode = Mode.GROUP,
    val singles: Mode = Mode.TRACK,
    val playlist: Mode = Mode.SMART,
    val other: Mode = Mode.SMART,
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
            .putString("singles", singles.name).putString("album", album.name)
            .putString("playlist", playlist.name).putString("other", other.name)
            .putBoolean("auto", auto).putBoolean("online", online)
            .putBoolean("local", local).putBoolean("cache", cache)
            .putBoolean("chargingOnly", chargingOnly).putBoolean("pausePlaying", pausePlaying)
            .putBoolean("fallbackTrack", fallbackTrack)
            .putInt("maxBoost", maxBoost).putInt("peakLimit", peakLimit).apply()
    }

    companion object {
        val defaults = Options()
        val targetRange = -23..-12
        val boostRange = 0..12
        val peakRange = -3..-1

        fun read(prefs: SharedPreferences) = Options(
            enabled = prefs.getBoolean("enabled", true),
            target = prefs.getInt("target", defaults.target).coerceIn(targetRange),
            album = prefs.mode("album") ?: Mode.GROUP,
            singles = prefs.mode("singles") ?: defaults.singles,
            playlist = prefs.queueMode("playlist"),
            other = prefs.queueMode("other"),
            auto = prefs.getBoolean("auto", true),
            online = prefs.getBoolean("online", true),
            local = prefs.getBoolean("local", true),
            cache = prefs.getBoolean("cache", true),
            chargingOnly = prefs.getBoolean("chargingOnly", false),
            pausePlaying = prefs.getBoolean("pausePlaying", false),
            fallbackTrack = prefs.getBoolean("fallbackTrack", defaults.fallbackTrack),
            maxBoost = prefs.getInt("maxBoost", defaults.maxBoost).coerceIn(boostRange),
            peakLimit = prefs.getInt("peakLimit", defaults.peakLimit).coerceIn(peakRange),
        )
    }
}

internal fun SharedPreferences.mode(key: String) = Mode.entries.firstOrNull { it.name == getString(key, null) }

// 旧版保存任意参数时也会写入 TRACK 默认值。单独设置的专辑和歌单不走此迁移。
private fun SharedPreferences.queueMode(key: String): Mode =
    mode(key)?.takeUnless { it == Mode.TRACK && !contains("singles") } ?: Mode.SMART
