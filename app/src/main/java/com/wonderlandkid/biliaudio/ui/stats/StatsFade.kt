package com.wonderlandkid.biliaudio.ui.stats

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion

/** 仅以榜单类型触发过渡，播放计数刷新时保持列表稳定。 */
@Composable
internal fun <T> StatsFade(mode: T, content: @Composable (T) -> Unit) {
    Crossfade(
        targetState = mode,
        animationSpec = tween(BiliMotion.StatsFadeMs, easing = BiliMotion.Emphasized),
        label = "StatsMode",
        content = content,
    )
}
