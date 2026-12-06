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
    val widthPercent: Int = MAX_WIDTH_PERCENT,
    val fixedBackgroundWidth: Boolean = false,
    val backgroundCoversTranslation: Boolean = true,
) {
    val canDecreaseSize: Boolean get() = sizeSp > MIN_SIZE_SP
    val canIncreaseSize: Boolean get() = sizeSp < MAX_SIZE_SP

    companion object {
        const val DEFAULT_SIZE_SP = 28
        const val MIN_SIZE_SP = 20
        const val MAX_SIZE_SP = 46
        const val SIZE_STEP_SP = 2
        const val MIN_WIDTH_PERCENT = 30
        const val MAX_WIDTH_PERCENT = 100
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
            widthPercent = prefs.getInt(KEY_WIDTH, DesktopLyricsAppearance.MAX_WIDTH_PERCENT)
                .coerceIn(DesktopLyricsAppearance.MIN_WIDTH_PERCENT, DesktopLyricsAppearance.MAX_WIDTH_PERCENT),
            fixedBackgroundWidth = prefs.getBoolean(KEY_FIXED_BACKGROUND_WIDTH, false),
            backgroundCoversTranslation = prefs.getBoolean(KEY_BACKGROUND_COVERS_TRANSLATION, true),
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

    @MainThread
    fun setWidthPercent(percent: Int) = save(state.value.copy(widthPercent = percent))

    @MainThread
    fun setFixedBackgroundWidth(fixed: Boolean) = save(state.value.copy(fixedBackgroundWidth = fixed))

    @MainThread
    fun setBackgroundCoversTranslation(covers: Boolean) =
        save(state.value.copy(backgroundCoversTranslation = covers))

    private fun save(value: DesktopLyricsAppearance) {
        if (value == state.value) return
        prefs.edit()
            .putString(KEY_COLOR, value.color.name)
            .putInt(KEY_SIZE, value.sizeSp)
            .putBoolean(KEY_BACKGROUND, value.backgroundEnabled)
            .putInt(KEY_WIDTH, value.widthPercent)
            .putBoolean(KEY_FIXED_BACKGROUND_WIDTH, value.fixedBackgroundWidth)
            .putBoolean(KEY_BACKGROUND_COVERS_TRANSLATION, value.backgroundCoversTranslation)
            .apply()
        state.value = value
    }

    private companion object {
        const val KEY_COLOR = "color"
        const val KEY_SIZE = "font_size_sp"
        const val KEY_BACKGROUND = "background_enabled"
        const val KEY_WIDTH = "width_percent"
        const val KEY_FIXED_BACKGROUND_WIDTH = "fixed_background_width"
        const val KEY_BACKGROUND_COVERS_TRANSLATION = "background_covers_translation"
    }
}
