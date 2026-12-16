package com.wonderlandkid.biliaudio.ui.player.lyrics

/** 歌词视觉参数：主行/译文/逐字扫光共用，避免各行各写一套透明度。 */
internal const val LYRIC_INACTIVE_ALPHA_DARK = 0.38f
internal const val LYRIC_INACTIVE_ALPHA_LIGHT = 0.45f
internal const val LYRIC_BROWSE_INACTIVE_ALPHA = 0.75f
internal const val LYRIC_ACTIVE_ALPHA = 1f
internal const val LYRIC_ACTIVE_TRANSLATION_ALPHA = 0.78f
internal const val LYRIC_WORD_UNSUNG_ALPHA = 0.55f

private const val LYRIC_BACKGROUND_DARK_LUMINANCE = 0.5f
private const val LYRIC_SWEEP_FONT_RATIO = 0.67f
internal const val LYRIC_SWEEP_MIN_DP = 12f
internal const val LYRIC_SWEEP_MAX_DP = 20f

/** 非当前行按背景明暗取 38%–45%：浅底黑字需要更高覆盖，深底浅字可稍低。 */
internal fun lyricInactiveAlpha(backgroundLuminance: Float): Float =
    if (backgroundLuminance < LYRIC_BACKGROUND_DARK_LUMINANCE) {
        LYRIC_INACTIVE_ALPHA_DARK
    } else {
        LYRIC_INACTIVE_ALPHA_LIGHT
    }

/** 手动浏览时把非当前行抬到约 75%，恢复跟随再淡回基础透明度。 */
internal fun lyricInactiveBrowsingAlpha(baseAlpha: Float, browseProgress: Float): Float {
    val t = browseProgress.coerceIn(0f, 1f)
    return baseAlpha + (LYRIC_BROWSE_INACTIVE_ALPHA - baseAlpha) * t
}

/** 当前行强调进度与手动浏览进度合成后的实际文字透明度。 */
internal fun lyricTextAlpha(
    inactiveAlpha: Float,
    activeAlpha: Float,
    activeProgress: Float,
    browseProgress: Float,
): Float {
    val browsingAlpha = lyricInactiveBrowsingAlpha(inactiveAlpha, browseProgress)
    val t = activeProgress.coerceIn(0f, 1f)
    return browsingAlpha + (activeAlpha - browsingAlpha) * t
}

/** 逐字扫光渐变带宽度：随字号在 12–20dp 之间收放。 */
internal fun lyricSweepWidthPx(fontSizePx: Float, minPx: Float, maxPx: Float): Float =
    (fontSizePx * LYRIC_SWEEP_FONT_RATIO).coerceIn(minPx, maxPx)

/** 渐变带沿阅读方向的两个 x 端点：fromX 为全透明端，toX 为完全已唱端。 */
internal data class LyricSweepGradient(val fromX: Float, val toX: Float)

/**
 * 计算单个字形 run 内的 12–20dp 柔和扫光渐变端点。
 *
 * 进度 0 时渐变带完全在阅读起点之外（整段未唱），进度 1 时完全移出终点之外（整段已唱），
 * 这样词尾收束不会从渐隐突然跳到全亮；左右端按 run 的 bidi 方向镜像。
 */
internal fun lyricSweepGradient(
    left: Float,
    right: Float,
    progress: Float,
    sweepWidthPx: Float,
    rightToLeft: Boolean,
): LyricSweepGradient {
    val width = (right - left).coerceAtLeast(0f)
    val p = progress.coerceIn(0f, 1f)
    val boundary = p * (width + sweepWidthPx)
    return if (rightToLeft) {
        LyricSweepGradient(
            fromX = right - boundary,
            toX = right - boundary + sweepWidthPx,
        )
    } else {
        LyricSweepGradient(
            fromX = left + boundary,
            toX = left + boundary - sweepWidthPx,
        )
    }
}
