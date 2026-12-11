package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

/** B 站品牌粉，默认主题种子色。 */
val BiliPink = Color(0xFFFB7299)

/**
 * 应用主题：Material 3 Expressive（v0.63.0 起）。
 *
 * 切歌换种子色时不在中间态重算色板，而是在「旧色板 → 新色板」之间逐 role 插值（v0.71.0）：
 * 直接动画种子色会让 materialkolor 每帧重算整套色板，中途会经过刺眼颜色并闪烁。
 * 两端都是成套配色，中点不会跑出色域。见 docs/DECISIONS.md D88。
 */
@Composable
fun BiliAudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    seedColor: Color = BiliPink,
    content: @Composable () -> Unit,
) {
    val palette = rememberDynamicColorScheme(
        seedColor = seedColor,
        isDark = darkTheme,
        style = if (seedColor.red == seedColor.green && seedColor.green == seedColor.blue) {
            PaletteStyle.Monochrome
        } else {
            PaletteStyle.Fidelity
        },
    )

    val target = remember(palette) { palette.withReadableContainers() }
    val transition = remember(darkTheme) { Animatable(1f) }
    var fromScheme by remember(darkTheme) { mutableStateOf(target) }
    var toScheme by remember(darkTheme) { mutableStateOf(target) }

    LaunchedEffect(target) {
        if (target == toScheme) return@LaunchedEffect
        fromScheme = lerpColorScheme(fromScheme, toScheme, transition.value)
        toScheme = target
        transition.snapTo(0f)
        transition.animateTo(1f, tween(BiliMotion.PaletteTransitionMs, easing = BiliMotion.EmphasizedDecelerate))
    }

    val scheme =
        if (transition.value >= 1f) toScheme
        else lerpColorScheme(fromScheme, toScheme, transition.value).withReadableContainers()

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = BiliTypography,
        shapes = BiliShapes,
        content = content,
    )
}

/** 两个色板之间逐 role 插值。 */
private fun lerpColorScheme(a: ColorScheme, b: ColorScheme, t: Float): ColorScheme = a.copy(
    primary = lerp(a.primary, b.primary, t),
    onPrimary = lerp(a.onPrimary, b.onPrimary, t),
    primaryContainer = lerp(a.primaryContainer, b.primaryContainer, t),
    onPrimaryContainer = lerp(a.onPrimaryContainer, b.onPrimaryContainer, t),
    inversePrimary = lerp(a.inversePrimary, b.inversePrimary, t),
    secondary = lerp(a.secondary, b.secondary, t),
    onSecondary = lerp(a.onSecondary, b.onSecondary, t),
    secondaryContainer = lerp(a.secondaryContainer, b.secondaryContainer, t),
    onSecondaryContainer = lerp(a.onSecondaryContainer, b.onSecondaryContainer, t),
    tertiary = lerp(a.tertiary, b.tertiary, t),
    onTertiary = lerp(a.onTertiary, b.onTertiary, t),
    tertiaryContainer = lerp(a.tertiaryContainer, b.tertiaryContainer, t),
    onTertiaryContainer = lerp(a.onTertiaryContainer, b.onTertiaryContainer, t),
    background = lerp(a.background, b.background, t),
    onBackground = lerp(a.onBackground, b.onBackground, t),
    surface = lerp(a.surface, b.surface, t),
    onSurface = lerp(a.onSurface, b.onSurface, t),
    surfaceVariant = lerp(a.surfaceVariant, b.surfaceVariant, t),
    onSurfaceVariant = lerp(a.onSurfaceVariant, b.onSurfaceVariant, t),
    surfaceTint = lerp(a.surfaceTint, b.surfaceTint, t),
    inverseSurface = lerp(a.inverseSurface, b.inverseSurface, t),
    inverseOnSurface = lerp(a.inverseOnSurface, b.inverseOnSurface, t),
    error = lerp(a.error, b.error, t),
    onError = lerp(a.onError, b.onError, t),
    errorContainer = lerp(a.errorContainer, b.errorContainer, t),
    onErrorContainer = lerp(a.onErrorContainer, b.onErrorContainer, t),
    outline = lerp(a.outline, b.outline, t),
    outlineVariant = lerp(a.outlineVariant, b.outlineVariant, t),
    scrim = lerp(a.scrim, b.scrim, t),
    surfaceBright = lerp(a.surfaceBright, b.surfaceBright, t),
    surfaceDim = lerp(a.surfaceDim, b.surfaceDim, t),
    surfaceContainer = lerp(a.surfaceContainer, b.surfaceContainer, t),
    surfaceContainerHigh = lerp(a.surfaceContainerHigh, b.surfaceContainerHigh, t),
    surfaceContainerHighest = lerp(a.surfaceContainerHighest, b.surfaceContainerHighest, t),
    surfaceContainerLow = lerp(a.surfaceContainerLow, b.surfaceContainerLow, t),
    surfaceContainerLowest = lerp(a.surfaceContainerLowest, b.surfaceContainerLowest, t),
)

// Fidelity 的容器在同一主题中也可能从浅变深，颜色插值时前景需要按实际背景重新校验。
internal fun ColorScheme.withReadableContainers(): ColorScheme {
    val primaryText = readableContainerForeground(onPrimaryContainer, primaryContainer)
    val secondaryText = readableContainerForeground(onSecondaryContainer, secondaryContainer)
    val tertiaryText = readableContainerForeground(onTertiaryContainer, tertiaryContainer)
    val errorText = readableContainerForeground(onErrorContainer, errorContainer)
    if (primaryText == onPrimaryContainer && secondaryText == onSecondaryContainer &&
        tertiaryText == onTertiaryContainer && errorText == onErrorContainer
    ) return this
    return copy(
        onPrimaryContainer = primaryText,
        onSecondaryContainer = secondaryText,
        onTertiaryContainer = tertiaryText,
        onErrorContainer = errorText,
    )
}

private fun readableContainerForeground(foreground: Color, container: Color): Color {
    val backgroundLight = container.luminance() + 0.05f
    val textLight = foreground.luminance() + 0.05f
    if (maxOf(backgroundLight, textLight) / minOf(backgroundLight, textLight) >= 4.5f) return foreground
    return if (backgroundLight / 0.05f >= 1.05f / backgroundLight) Color.Black else Color.White
}
