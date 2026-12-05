package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import androidx.annotation.MainThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class DesktopLyricsColor(val label: String, val argb: Int) {
    WHITE("白色", 0xFFFFFFFF.toInt()),
    BLUE("浅蓝", 0xFF90CAF9.toInt()),
    GREEN("薄荷绿", 0xFFA5E6BA.toInt()),
    PINK("珊瑚粉", 0xFFFFA8B6.toInt()),
}

internal data class DesktopLyricsAppearance(
    val color: DesktopLyricsColor = DesktopLyricsColor.WHITE,
    val sizeSp: Int = DEFAULT_SIZE_SP,
    val backgroundEnabled: Boolean = true,
) {
    val canDecreaseSize: Boolean get() = sizeSp > MIN_SIZE_SP
    val canIncreaseSize: Boolean get() = sizeSp < MAX_SIZE_SP

    companion object {
        const val DEFAULT_SIZE_SP = 28
        const val MIN_SIZE_SP = 20
        const val MAX_SIZE_SP = 46
        const val SIZE_STEP_SP = 2
    }
}

/** 仅保存桌面展示偏好，与歌词文件、音乐库和归档各自独立。 */
internal class DesktopLyricsAppearancePreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("desktop_lyrics_appearance", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        DesktopLyricsAppearance(
            color = prefs.getString(KEY_COLOR, null)?.let { name ->
                DesktopLyricsColor.entries.firstOrNull { it.name == name }
            } ?: DesktopLyricsColor.WHITE,
            sizeSp = prefs.getInt(KEY_SIZE, DesktopLyricsAppearance.DEFAULT_SIZE_SP)
                .coerceIn(DesktopLyricsAppearance.MIN_SIZE_SP, DesktopLyricsAppearance.MAX_SIZE_SP),
            backgroundEnabled = prefs.getBoolean(KEY_BACKGROUND, true),
        ),
    )
    val appearance = state.asStateFlow()

    @MainThread
    fun setColor(color: DesktopLyricsColor) = save(state.value.copy(color = color))

    @MainThread
    fun adjustSize(deltaSp: Int) {
        val size = (state.value.sizeSp + deltaSp)
            .coerceIn(DesktopLyricsAppearance.MIN_SIZE_SP, DesktopLyricsAppearance.MAX_SIZE_SP)
        save(state.value.copy(sizeSp = size))
    }

    @MainThread
    fun setBackgroundEnabled(enabled: Boolean) = save(state.value.copy(backgroundEnabled = enabled))

    private fun save(value: DesktopLyricsAppearance) {
        if (value == state.value) return
        prefs.edit()
            .putString(KEY_COLOR, value.color.name)
            .putInt(KEY_SIZE, value.sizeSp)
            .putBoolean(KEY_BACKGROUND, value.backgroundEnabled)
            .apply()
        state.value = value
    }

    private companion object {
        const val KEY_COLOR = "color"
        const val KEY_SIZE = "font_size_sp"
        const val KEY_BACKGROUND = "background_enabled"
    }
}
