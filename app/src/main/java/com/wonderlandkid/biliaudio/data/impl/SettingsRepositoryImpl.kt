package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import android.content.SharedPreferences
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.CacheQuality
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 设置仓库：SharedPreferences 持久化，StateFlow 暴露给 UI/播放层订阅。 */
class SettingsRepositoryImpl(context: Context) : SettingsRepository {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override suspend fun setCacheQuality(quality: CacheQuality) {
        prefs.edit().putString(KEY_CACHE_QUALITY, quality.name).apply()
        _settings.update { it.copy(cacheQuality = quality) }
    }

    override suspend fun setAudioQuality(preference: AudioQualityPreference) {
        prefs.edit().putString(KEY_AUDIO_QUALITY, preference.name).apply()
        _settings.update { it.copy(audioQuality = preference) }
    }

    override suspend fun setDiagnosticLogsEnabled(enabled: Boolean) {
        if (!enabled) Diag.log("App", "diagnostic logs disabled")
        prefs.edit().putBoolean(KEY_DIAGNOSTIC_LOGS, enabled).apply()
        Diag.enabled = enabled
        if (enabled) Diag.log("App", "diagnostic logs enabled")
        _settings.update { it.copy(diagnosticLogsEnabled = enabled) }
    }

    override suspend fun setHomeStatsMode(mode: HomeStatsMode) {
        prefs.edit().putString(KEY_HOME_STATS_MODE, mode.name).apply()
        _settings.update { it.copy(homeStatsMode = mode) }
    }

    override suspend fun setDesktopLyricsEnabled(enabled: Boolean) {
        // 关闭或重新开启都从未锁定态开始，两项设置在同一次更新里发布。
        prefs.edit()
            .putBoolean(KEY_DESKTOP_LYRICS, enabled)
            .putBoolean(KEY_DESKTOP_LYRICS_LOCKED, false)
            .apply()
        _settings.update { it.copy(desktopLyricsEnabled = enabled, desktopLyricsLocked = false) }
    }

    override suspend fun setDesktopLyricsLocked(locked: Boolean) {
        if (!_settings.value.desktopLyricsEnabled) return
        prefs.edit().putBoolean(KEY_DESKTOP_LYRICS_LOCKED, locked).apply()
        _settings.update { it.copy(desktopLyricsLocked = locked) }
    }

    override suspend fun setDesktopLyricsPosition(xFraction: Float?, yFraction: Float?) {
        val editor = prefs.edit()
        if (xFraction == null || yFraction == null) {
            editor.remove(KEY_DESKTOP_LYRICS_X).remove(KEY_DESKTOP_LYRICS_Y)
        } else {
            editor.putFloat(KEY_DESKTOP_LYRICS_X, xFraction.coerceIn(0f, 1f))
            editor.putFloat(KEY_DESKTOP_LYRICS_Y, yFraction.coerceIn(0f, 1f))
        }
        editor.apply()
        _settings.update {
            it.copy(
                desktopLyricsXFraction = xFraction?.coerceIn(0f, 1f),
                desktopLyricsYFraction = yFraction?.coerceIn(0f, 1f),
            )
        }
    }

    override suspend fun setDarkTheme(dark: Boolean?) {
        val editor = prefs.edit()
        when (dark) {
            null -> editor.remove(KEY_DARK_THEME)
            true -> editor.putBoolean(KEY_DARK_THEME, true)
            false -> editor.putBoolean(KEY_DARK_THEME, false)
        }
        editor.apply()
        _settings.update { it.copy(darkTheme = dark) }
    }

    private fun loadSettings(): AppSettings {
        val quality = prefs.getString(KEY_AUDIO_QUALITY, null)
            ?.let { name -> runCatching { AudioQualityPreference.valueOf(name) }.getOrNull() }
            ?: AudioQualityPreference.AUTO
        // 未设置过 → null（跟随系统）
        val dark = if (prefs.contains(KEY_DARK_THEME)) prefs.getBoolean(KEY_DARK_THEME, false) else null
        // 默认开启；老用户显式关闭过则保持关闭。
        val diagnosticLogs = prefs.getBoolean(KEY_DIAGNOSTIC_LOGS, true)
        val homeStatsMode = prefs.getString(KEY_HOME_STATS_MODE, null)
            ?.let { name -> runCatching { HomeStatsMode.valueOf(name) }.getOrNull() }
            ?: HomeStatsMode.ALBUM_LISTEN_TIME
        val desktopLyricsEnabled = prefs.getBoolean(KEY_DESKTOP_LYRICS, false)
        return AppSettings(
            audioQuality = quality,
            cacheQuality = CacheQuality.entries.find { it.name == prefs.getString(KEY_CACHE_QUALITY, null) }
                ?: CacheQuality.FOLLOW,
            darkTheme = dark,
            diagnosticLogsEnabled = diagnosticLogs,
            homeStatsMode = homeStatsMode,
            desktopLyricsEnabled = desktopLyricsEnabled,
            desktopLyricsLocked = desktopLyricsEnabled && prefs.getBoolean(KEY_DESKTOP_LYRICS_LOCKED, false),
            desktopLyricsXFraction = prefs.getFloat(KEY_DESKTOP_LYRICS_X, -1f).takeIf { it in 0f..1f },
            desktopLyricsYFraction = prefs.getFloat(KEY_DESKTOP_LYRICS_Y, -1f).takeIf { it in 0f..1f },
        )
    }

    private companion object {
        const val PREFS_NAME = "biliaudio_settings"
        const val KEY_CACHE_QUALITY = "cache_quality"
        const val KEY_AUDIO_QUALITY = "audio_quality"
        const val KEY_DARK_THEME = "dark_theme"
        const val KEY_DIAGNOSTIC_LOGS = "diagnostic_logs_enabled"
        const val KEY_HOME_STATS_MODE = "home_stats_mode"
        const val KEY_DESKTOP_LYRICS = "desktop_lyrics_enabled"
        const val KEY_DESKTOP_LYRICS_LOCKED = "desktop_lyrics_locked"
        const val KEY_DESKTOP_LYRICS_X = "desktop_lyrics_x"
        const val KEY_DESKTOP_LYRICS_Y = "desktop_lyrics_y"
    }
}
