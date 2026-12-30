package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/**
 * 全局动效 token。新增动效先在这里加 token，再到 docs/MOTION.md 补表；
 * 曲线选型依据见 docs/MOTION.md。
 */
object BiliMotion {
    fun recentAlbumSnap(thresholdPx: Float) =
        spring<Float>(stiffness = 2200f, visibilityThreshold = thresholdPx)

    // 对齐 Pager 手势松手时的吸附参数，按钮翻页也使用相同的像素阈值。
    val PlayerPageSnap = spring<Float>(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f)

    // M3 easing（页面转场/退场用；push/pop 固定 500ms，不跟手势速度联动）
    const val AudioLabelFadeMs = 220
    const val SpectrumRiseMs = 50
    const val SpectrumFallMs = 120
    const val PlayerGlowDriftLoopMs = 28_000
    const val MeshLoopMs = 48_000
    const val MeshFrameNs = 1_000_000_000L / 30
    const val PlayerGlowStartMs = 1_250

    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 层级页面 push/pop 固定时长（ms）。 */
    const val PageTransitionMs = 500

    const val PaletteTransitionMs = 420

    /** 迷你播放条显示/隐藏（ms）。 */
    const val MiniPlayerEnterMs = 280
    const val MiniPlayerExitMs = 220

    /** Tab 列表入场：基础 320ms + 每项 50ms（封顶 650ms），交错 45ms。 */
    const val EntranceBaseMs = 320
    const val EntranceStepMs = 50
    const val EntranceMaxMs = 650
    const val EntranceStaggerMs = 45

    /** 播放键形状变形（圆 ↔ 饼干形），只在播放/暂停切换时触发。 */
    const val PlayShapeMorphMs = 240

    /** 歌词自动滚动到当前行（长缓出）；当前行/手动浏览强调进入、退出过渡。 */
    const val LyricsScrollMs = 520
    const val LyricsEnterMs = 200
    const val LyricsExitMs = 350
}
