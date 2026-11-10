package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 哔哩专辑主题（v0.29.0 重做）。
 *
 * 设计方向：Editorial + Spatial + Modern Skeuomorphism。
 * - 中性色打底（暖纸白 / 深石墨），**不再用 Dynamic Color 决定页面背景**；
 * - 强调色默认是克制的暖铜色，实际页面会由专辑封面取色后通过 [ArtworkAmbient] 局部覆盖；
 * - 保留 M3 的语义颜色/对比度/状态管理能力，但视觉语言不再是 M3 默认的样子。
 *
 * 参考色值（探索方向，已微调保证对比度）：
 * - Dark：bg #101114 · surface #1A1C20 · elevated #22252A · text #F2F0EA · secondary #9A9DA5
 * - Light：bg #F3F2EE · surface #FBFAF7 · elevated #FFFFFF · text #222327 · secondary #777A80
 */

// ---------------------------------------------------------------------------
// 语义色板
// ---------------------------------------------------------------------------

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF8A5424),
    onPrimary = Color(0xFFFFFBF6),
    primaryContainer = Color(0xFFF2E3D2),
    onPrimaryContainer = Color(0xFF2E1B08),
    inversePrimary = Color(0xFFE8C39E),
    secondary = Color(0xFF6B665D),
    onSecondary = Color(0xFFFFFBF6),
    secondaryContainer = Color(0xFFEDE7DB),
    onSecondaryContainer = Color(0xFF221F19),
    tertiary = Color(0xFF4C6355),
    onTertiary = Color(0xFFFFFBF6),
    tertiaryContainer = Color(0xFFDCE9DE),
    onTertiaryContainer = Color(0xFF0F2016),
    background = Color(0xFFF3F2EE),
    onBackground = Color(0xFF222327),
    surface = Color(0xFFF3F2EE),
    onSurface = Color(0xFF222327),
    surfaceVariant = Color(0xFFE7E5DF),
    onSurfaceVariant = Color(0xFF6F7278),
    surfaceTint = Color(0xFF8A5424),
    inverseSurface = Color(0xFF2E2F33),
    inverseOnSurface = Color(0xFFF5F3EE),
    error = Color(0xFFA63A2E),
    onError = Color(0xFFFFFBF6),
    errorContainer = Color(0xFFF8DBD6),
    onErrorContainer = Color(0xFF410E06),
    outline = Color(0xFFC9C6BE),
    outlineVariant = Color(0xFFE0DDD5),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFBFAF7),
    surfaceDim = Color(0xFFE7E5DF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBFAF7),
    surfaceContainer = Color(0xFFEFEEE9),
    surfaceContainerHigh = Color(0xFFE9E7E1),
    surfaceContainerHighest = Color(0xFFE3E1DA),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFD8A879),
    onPrimary = Color(0xFF2B1A0B),
    primaryContainer = Color(0xFF3B2A18),
    onPrimaryContainer = Color(0xFFF3DEC5),
    inversePrimary = Color(0xFF8A5424),
    secondary = Color(0xFFB8B2A7),
    onSecondary = Color(0xFF2C2A26),
    secondaryContainer = Color(0xFF34322D),
    onSecondaryContainer = Color(0xFFE6E1D7),
    tertiary = Color(0xFFA8BFAE),
    onTertiary = Color(0xFF12251A),
    tertiaryContainer = Color(0xFF24382A),
    onTertiaryContainer = Color(0xFFD3E8D8),
    background = Color(0xFF101114),
    onBackground = Color(0xFFF2F0EA),
    surface = Color(0xFF101114),
    onSurface = Color(0xFFF2F0EA),
    surfaceVariant = Color(0xFF26292F),
    onSurfaceVariant = Color(0xFF9A9DA5),
    surfaceTint = Color(0xFFD8A879),
    inverseSurface = Color(0xFFF2F0EA),
    inverseOnSurface = Color(0xFF222327),
    error = Color(0xFFE08B7E),
    onError = Color(0xFF3D0B04),
    errorContainer = Color(0xFF5C1F16),
    onErrorContainer = Color(0xFFF7DAD5),
    outline = Color(0xFF3C4048),
    outlineVariant = Color(0xFF2A2D33),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2A2D33),
    surfaceDim = Color(0xFF101114),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF15161A),
    surfaceContainer = Color(0xFF1A1C20),
    surfaceContainerHigh = Color(0xFF22252A),
    surfaceContainerHighest = Color(0xFF2A2D33),
)

// ---------------------------------------------------------------------------
// 设计系统扩展 token
// ---------------------------------------------------------------------------

/**
 * 在 M3 语义色之外、编辑式设计需要的派生色。
 *
 * 页面优先使用这些可读性更强的命名（而不是到处 `colorScheme.surfaceContainerHigh`）。
 */
@Immutable
data class BiliExtras(
    val isDark: Boolean,
    val background: Color,
    val surfaceLow: Color,
    val surfaceHigh: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val shadow: Color,
)

private fun extrasFor(colors: ColorScheme, isDark: Boolean): BiliExtras = BiliExtras(
    isDark = isDark,
    background = colors.background,
    surfaceLow = colors.surfaceContainerLow,
    surfaceHigh = colors.surfaceContainerHigh,
    hairline = colors.outlineVariant.copy(alpha = if (isDark) 0.7f else 0.9f),
    hairlineStrong = colors.outline.copy(alpha = 0.55f),
    textPrimary = colors.onSurface,
    textSecondary = colors.onSurfaceVariant,
    textTertiary = colors.onSurfaceVariant.copy(alpha = 0.62f),
    accent = colors.primary,
    accentSecondary = colors.tertiary,
    onAccent = colors.onPrimary,
    accentSoft = if (isDark) colors.primary.copy(alpha = 0.16f) else colors.primary.copy(alpha = 0.10f),
    shadow = Color.Black.copy(alpha = if (isDark) 0.55f else 0.18f),
)

val LocalBiliExtras = staticCompositionLocalOf {
    extrasFor(LightColors, isDark = false)
}

// ---------------------------------------------------------------------------
// 专辑封面取色：局部氛围（页面的「空间」来源）
// ---------------------------------------------------------------------------

/**
 * 由专辑封面提取出的局部氛围色。
 *
 * 只用于当前页面的背景氛围、进度条、少量强调；不改变全局语义色，
 * 因此不会出现「整个 App 背景被 Dynamic Color 决定」的问题。
 */
@Immutable
data class ArtworkAmbient(
    val accent: Color,
    val accentSecondary: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
    val isDark: Boolean,
)

/** 页面可用 `LocalArtworkAmbient` 读取当前封面氛围（未提供时回退到主题中性色）。 */
val LocalArtworkAmbient = staticCompositionLocalOf<ArtworkAmbient?> { null }

/** 由当前主题生成的默认（无封面）氛围。 */
@Composable
fun defaultArtworkAmbient(): ArtworkAmbient {
    val extras = LocalBiliExtras.current
    return ArtworkAmbient(
        accent = extras.accent,
        accentSecondary = MaterialTheme.colorScheme.tertiary,
        backdropTop = if (extras.isDark) {
            lerp(extras.accent, extras.background, 0.82f)
        } else {
            lerp(extras.accent, extras.background, 0.90f)
        },
        backdropBottom = extras.background,
        isDark = extras.isDark,
    )
}

/**
 * 应用主题。
 *
 * 注意：不再使用 material-kolor 的 Dynamic Color 生成整个色板——
 * 背景/文字是固定的中性色，强调色由专辑封面局部提供（[LocalArtworkAmbient]）。
 * 传入的 [seedColor] 仅为兼容旧调用保留，当前不参与取色。
 */
@Composable
fun BiliAudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    @Suppress("UNUSED_PARAMETER") seedColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val extras = extrasFor(colorScheme, darkTheme)
    CompositionLocalProvider(LocalBiliExtras provides extras) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BiliTypography,
            shapes = BiliShapes,
            content = content,
        )
    }
}
