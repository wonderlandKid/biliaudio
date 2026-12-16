package com.wonderlandkid.biliaudio.ui.player.lyrics

/** 歌词视觉参数：主行/译文/逐字扫光共用，避免各行各写一套透明度。 */
internal const val LYRIC_INACTIVE_ALPHA_DARK = 0.38f
internal const val LYRIC_INACTIVE_ALPHA_LIGHT = 0.45f
internal const val LYRIC_INACTIVE_TRANSLATION_ALPHA_DARK = 0.42f
internal const val LYRIC_INACTIVE_TRANSLATION_ALPHA_LIGHT = 0.48f
internal const val LYRIC_BROWSE_INACTIVE_ALPHA = 0.62f
internal const val LYRIC_BROWSE_ACTIVE_UNSUNG_ALPHA = 0.72f
internal const val LYRIC_ACTIVE_ALPHA = 1f
internal const val LYRIC_ACTIVE_TRANSLATION_ALPHA = 0.92f
internal const val LYRIC_WORD_UNSUNG_ALPHA = 0.60f

private const val LYRIC_BACKGROUND_DARK_LUMINANCE = 0.5f
private const val LYRIC_SWEEP_WORD_RATIO = 0.5f
internal const val LYRIC_SWEEP_MIN_DP = 18f
internal const val LYRIC_SWEEP_MAX_DP = 28f

/** 非当前行按背景明暗取 38%–45%：浅底黑字需要更高覆盖，深底浅字可稍低。 */
internal fun lyricInactiveAlpha(backgroundLuminance: Float): Float =
    if (backgroundLuminance < LYRIC_BACKGROUND_DARK_LUMINANCE) {
        LYRIC_INACTIVE_ALPHA_DARK
    } else {
        LYRIC_INACTIVE_ALPHA_LIGHT
    }

/** 非当前译文略高于原文，弥补小字号在浅底/深底上的可读性。 */
internal fun lyricInactiveTranslationAlpha(backgroundLuminance: Float): Float =
    if (backgroundLuminance < LYRIC_BACKGROUND_DARK_LUMINANCE) {
        LYRIC_INACTIVE_TRANSLATION_ALPHA_DARK
    } else {
        LYRIC_INACTIVE_TRANSLATION_ALPHA_LIGHT
    }

/** 手动浏览时把非当前行抬到约 62%，恢复跟随再淡回基础透明度。 */
internal fun lyricInactiveBrowsingAlpha(baseAlpha: Float, browseProgress: Float): Float {
    val t = browseProgress.coerceIn(0f, 1f)
    return baseAlpha + (LYRIC_BROWSE_INACTIVE_ALPHA - baseAlpha) * t
}

/** 浏览时当前行的未唱文字同步抬高，始终比被抬亮的其他句更突出。 */
internal fun lyricBrowsingActiveAlpha(activeAlpha: Float, browseProgress: Float): Float {
    val target = maxOf(activeAlpha, LYRIC_BROWSE_ACTIVE_UNSUNG_ALPHA).coerceAtMost(LYRIC_ACTIVE_ALPHA)
    val t = browseProgress.coerceIn(0f, 1f)
    return activeAlpha + (target - activeAlpha) * t
}

/** 当前行强调进度与手动浏览进度合成后的实际文字透明度。 */
internal fun lyricTextAlpha(
    inactiveAlpha: Float,
    activeAlpha: Float,
    activeProgress: Float,
    browseProgress: Float,
): Float {
    val browsingInactiveAlpha = lyricInactiveBrowsingAlpha(inactiveAlpha, browseProgress)
    val browsingActiveAlpha = lyricBrowsingActiveAlpha(activeAlpha, browseProgress)
    val t = activeProgress.coerceIn(0f, 1f)
    return browsingInactiveAlpha + (browsingActiveAlpha - browsingInactiveAlpha) * t
}

/** 逐字扫光渐变带宽度：随词宽在 18–28dp 之间收放，短词和长词都不会过宽/过窄。 */
internal fun lyricSweepWidthPx(wordWidthPx: Float, minPx: Float, maxPx: Float): Float =
    (wordWidthPx * LYRIC_SWEEP_WORD_RATIO).coerceIn(minPx, maxPx)

/** 渐变带沿阅读方向的两个 x 端点：fromX 为全透明端，toX 为完全已唱端。 */
internal data class LyricSweepGradient(val fromX: Float, val toX: Float)

/**
 * 计算渐变带以 [frontX] 为中点时的两个 x 端点。
 *
 * 进度 0/1 时调用方把前缘放在词外半带宽处，整词从未唱平滑过渡到已唱；左右端按 bidi 方向镜像。
 */
internal fun lyricSweepGradient(
    frontX: Float,
    sweepWidthPx: Float,
    rightToLeft: Boolean,
): LyricSweepGradient {
    val half = sweepWidthPx.coerceAtLeast(0f) / 2f
    return if (rightToLeft) {
        LyricSweepGradient(fromX = frontX - half, toX = frontX + half)
    } else {
        LyricSweepGradient(fromX = frontX + half, toX = frontX - half)
    }
}

/** 连续词链内的前缘位置按时间线性插值；边界处相邻词共用同一个前缘值。 */
internal fun lyricSweepFront(startFrontX: Float, endFrontX: Float, progress: Float): Float =
    startFrontX + (endFrontX - startFrontX) * progress.coerceIn(0f, 1f)

/** 只有首尾时间真正相接的相邻词才共用渐变带；停顿、提前或重叠都各自成段。 */
internal fun lyricSweepWordsAreContinuous(previousEndMs: Long, nextStartMs: Long): Boolean =
    nextStartMs == previousEndMs

/** 左下角「回到当前歌词」按钮状态：根据当前句相对视口的位置给出箭头方向。 */
internal enum class LyricReturnButtonState { Hidden, CurrentAbove, CurrentBelow }

internal fun lyricReturnButtonState(
    currentIndex: Int,
    browsing: Boolean,
    firstVisibleIndex: Int?,
    lastVisibleIndex: Int?,
    currentVisible: Boolean,
): LyricReturnButtonState {
    if (!browsing || currentIndex < 0 || currentVisible) return LyricReturnButtonState.Hidden
    if (firstVisibleIndex == null || lastVisibleIndex == null) return LyricReturnButtonState.Hidden
    return when {
        currentIndex < firstVisibleIndex -> LyricReturnButtonState.CurrentAbove
        currentIndex > lastVisibleIndex -> LyricReturnButtonState.CurrentBelow
        else -> LyricReturnButtonState.Hidden
    }
}
