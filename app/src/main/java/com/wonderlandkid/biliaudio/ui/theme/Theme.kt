package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

/** B 站品牌粉，默认主题种子色。 */
val BiliPink = Color(0xFFFB7299)

/**
 * 应用主题：Material 3 Expressive（v0.63.0 起）。
 *
 * 用 [MaterialExpressiveTheme] 而非 MaterialTheme，是为了让 M3 组件走 expressive 的
 * motion scheme（弹簧空间运动）；色板仍由封面种子色动态生成，扁平、无液态玻璃。
 * 见 docs/M3_EXPRESSIVE_PLAN.md / docs/DECISIONS.md D88。
 */
@Composable
fun BiliAudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    seedColor: Color = BiliPink,
    content: @Composable () -> Unit,
) {
    val colorScheme = rememberDynamicColorScheme(
        seedColor = seedColor,
        isDark = darkTheme,
        // v0.64.0：TonalSpot 偏灰，换 Expressive 提高彩度，让封面种子色"咬得住"。
        style = PaletteStyle.Vibrant,
    )
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = BiliTypography,
        shapes = BiliShapes,
        content = content,
    )
}
