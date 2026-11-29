package com.wonderlandkid.biliaudio.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * 底部悬浮迷你播放条：Haze 毛玻璃 + 点击打开播放页；上滑展开由 AppNavHost 的拖拽逻辑驱动。
 *
 * @param dragModifier 外层的垂直拖拽 Modifier（驱动播放页展开进度）
 */
@Composable
fun MiniPlayerBar(
    state: PlaybackState,
    onClick: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    /** 卡片 Haze/边框的 alpha；展开时淡出，让下面的播放页卡片接管背景。 */
    backgroundAlpha: Float = 1f,
    /** 曲名/艺术家的 alpha；播放页同名内容出现时淡出。 */
    labelsAlpha: Float = 1f,
    /** 迷你条自身封面的 alpha；共享封面 overlay 接管后立即隐藏，避免双封面。 */
    coverAlpha: Float = 1f,
    /** 上一首/播放/下一首的 alpha；播放页底部控制出现时才淡出。 */
    controlsAlpha: Float = 1f,
    dragModifier: Modifier = Modifier,
    /** 迷你条卡片窗口 rect，作为展开表面起点。 */
    onBarBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    /** 共享封面源 rect。 */
    onCoverBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
) {
    val track = state.currentTrack
    AnimatedVisibility(
        visible = track != null,
        enter = slideInVertically(
            animationSpec = tween(
                durationMillis = BiliMotion.MiniPlayerEnterMs,
                easing = BiliMotion.EmphasizedDecelerate,
            ),
        ) { it / 2 } + fadeIn(
            animationSpec = tween(
                durationMillis = BiliMotion.MiniPlayerEnterMs,
                easing = BiliMotion.EmphasizedDecelerate,
            ),
        ),
        exit = slideOutVertically(
            animationSpec = tween(
                durationMillis = BiliMotion.MiniPlayerExitMs,
                easing = BiliMotion.EmphasizedAccelerate,
            ),
        ) { it / 2 } + fadeOut(
            animationSpec = tween(
                durationMillis = BiliMotion.MiniPlayerExitMs,
                easing = BiliMotion.EmphasizedAccelerate,
            ),
        ),
        modifier = modifier,
    ) {
        if (track == null) return@AnimatedVisibility
        val cover = state.queue.getOrNull(state.currentIndex)?.coverModel()
        // v0.38 起迷你条只作为「连续展开 morph 层」的起点，不再做自身的拉伸；
        // 展开过程由 AppLayerHost 的 PlayerSheetLayer 完成。
        val coverSize = 48.dp
        val contentVerticalPadding = Spacing.sm + 2.dp
        val shape = RoundedCornerShape(24.dp)
        val containerColor = MaterialTheme.colorScheme.surfaceContainer
        val onContainer = MaterialTheme.colorScheme.onSurface
        val blurStyle = remember(containerColor) {
            val glassTint = HazeColorEffect.tint(
                color = containerColor.copy(alpha = 0.22f),
                blendMode = BlendMode.SrcOver,
            )
            val fallbackTint = HazeColorEffect.tint(
                color = containerColor.copy(alpha = 0.90f),
                blendMode = BlendMode.SrcOver,
            )
            HazeBlurStyle {
                // 更深的毛玻璃：更大的 blur radius + 更低的底色占比
                blurRadius(36.dp)
                backgroundColor(containerColor.copy(alpha = 0.16f))
                colorEffects(listOf(glassTint))
                fallbackColorEffect(fallbackTint)
                noiseFactor(0.05f)
                alpha(1f)
            }
        }
        // v0.59.3：材质统一为毛玻璃（展开/收起过渡中不再切成不透明底），
        // 否则从播放页收回到迷你条时会在最后一刻出现「不透明 → 模糊」的突变。
        // 过渡中迷你条始终位于播放页表面之下或被同形状的表面背景覆盖，毛玻璃不会透出残影。
        val glassModifier =
            if (hazeState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.hazeBlur(
                    input = HazeInput.Sources(hazeState),
                    style = blurStyle,
                    performanceMode = HazePerformanceMode.Balanced,
                )
            } else {
                Modifier.background(containerColor.copy(alpha = 0.94f))
            }

        // 维测：迷你条毛玻璃/降级模式（每次内容组合记一次，排查“模糊失效/变成半透明”）。
        LaunchedEffect(Unit) {
            val mode = when {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "translucent(api<31)"
                hazeState == null -> "translucent(no haze source)"
                else -> "blur"
            }
            Diag.log(DiagTag.SURFACE, "miniBar glass=$mode api=${Build.VERSION.SDK_INT}")
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.xs)
                .then(dragModifier)
                .clickable(onClick = onClick)
                .onGloballyPositioned { onBarBounds(it.boundsInWindow()) },
            shape = shape,
            color = Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Box {
                // 背景单独一层：展开时只淡 Haze/边框，曲名/控制仍留在卡片内。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = backgroundAlpha }
                        .clip(shape)
                        .then(glassModifier)
                        .border(1.dp, onContainer.copy(alpha = 0.06f), shape),
                )
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = contentVerticalPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverImage(
                        url = cover,
                        modifier = Modifier
                            .size(coverSize)
                            .graphicsLayer { alpha = coverAlpha }
                            .onGloballyPositioned { onCoverBounds(it.boundsInWindow()) },
                        cornerRadius = 16.dp,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = Spacing.md)
                            .graphicsLayer { alpha = labelsAlpha },
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = onContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.queue.getOrNull(state.currentIndex)?.artist.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = onContainer.copy(alpha = 0.66f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onPrevious,
                        modifier = Modifier.graphicsLayer { alpha = controlsAlpha },
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = "上一首",
                            tint = onContainer.copy(alpha = 0.86f),
                        )
                    }
                    FilledIconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer { alpha = controlsAlpha },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.graphicsLayer { alpha = controlsAlpha },
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = "下一首",
                            tint = onContainer.copy(alpha = 0.86f),
                        )
                    }
                }
            }
        }
    }
}
