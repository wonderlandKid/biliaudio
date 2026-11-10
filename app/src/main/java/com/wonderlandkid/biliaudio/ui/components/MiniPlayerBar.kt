package com.wonderlandkid.biliaudio.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * 底部悬浮迷你播放条（v0.29.0 编辑式/设备感重设计）。
 *
 * 视觉：
 * - **Haze 毛玻璃保留**（API31+；低版本/软件渲染 fallback 高不透明度）：模糊半径比旧版更克制，
 *   半透明 tint + 细 hairline 边，像一块悬浮在内容上的「玻璃面板」；
 * - 形状 14dp 圆角、高度 64dp，内部进度线贴着底边（2dp，强调色），不再用粗色块；
 * - 左：40dp 封面（真实投影 + 4dp 圆角）；中：歌名 / 艺术家两行；右：上一首、34dp 实体播放键、下一首。
 * - 播放键是**实色渐变圆钮 + 微投影 + 内高光**（Modern Skeuomorphism 的「设备按键」质感）。
 *
 * 行为（保持不变）：
 * - [AnimatedVisibility] 显隐（[BiliMotion.MiniPlayerEnterMs] / [BiliMotion.MiniPlayerExitMs]）；
 * - 点击整条 → [onClick]（打开正在播放页）；
 * - [dragModifier] 由外层驱动「跟手上滑展开」，组件本身不消费拖拽；
 * - [hazeState] 为空或低版本时自动回退到半透明底色。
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
    dragModifier: Modifier = Modifier,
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

        val extras = LocalBiliExtras.current
        val entry = state.queue.getOrNull(state.currentIndex)
        val cover = entry?.coverModel()
        val artist = entry?.artist?.takeIf { it.isNotBlank() } ?: entry?.albumTitle.orEmpty()

        val shape = RoundedCornerShape(14.dp)
        val containerColor = extras.surfaceLow
        val blurStyle = remember(containerColor) {
            val glassTint = HazeColorEffect.tint(
                color = containerColor.copy(alpha = 0.20f),
                blendMode = BlendMode.SrcOver,
            )
            val fallbackTint = HazeColorEffect.tint(
                color = containerColor.copy(alpha = 0.92f),
                blendMode = BlendMode.SrcOver,
            )
            HazeBlurStyle {
                // 比旧版更克制的毛玻璃：半径更小、底色占比略高，保证文字对比度。
                blurRadius(28.dp)
                backgroundColor(containerColor.copy(alpha = 0.20f))
                colorEffects(listOf(glassTint))
                fallbackColorEffect(fallbackTint)
                noiseFactor(0.04f)
                alpha(1f)
            }
        }
        val glassModifier =
            if (hazeState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.hazeBlur(
                    input = HazeInput.Sources(hazeState),
                    style = blurStyle,
                    performanceMode = HazePerformanceMode.Balanced,
                )
            } else {
                Modifier.background(
                    containerColor.copy(alpha = if (extras.isDark) 0.96f else 0.94f),
                )
            }

        // 底部 2dp 进度线：只用已有的 state.positionMs / state.trackDurationMs，不新增数据。
        val rawProgress = if (state.trackDurationMs > 0L) {
            (state.positionMs.toFloat() / state.trackDurationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val progress by animateFloatAsState(
            targetValue = rawProgress,
            animationSpec = tween(
                durationMillis = BiliMotion.Medium2,
                easing = BiliMotion.Standard,
            ),
            label = "miniPlayerProgress",
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.xs)
                .shadow(
                    elevation = BiliElevation.control,
                    shape = shape,
                    clip = false,
                    ambientColor = extras.shadow,
                    spotColor = extras.shadow,
                )
                .clip(shape)
                .then(glassModifier)
                .border(0.7.dp, extras.hairlineStrong, shape)
                .then(dragModifier)
                .clickable(onClick = onClick),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.miniPlayerHeight),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = Spacing.sm, end = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumArtwork(
                        url = cover,
                        modifier = Modifier.size(40.dp),
                        cornerRadius = 4.dp,
                        elevation = BiliElevation.control,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = Spacing.md),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = extras.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = extras.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    MiniTransportIcon(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "上一首",
                        onClick = onPrevious,
                        tint = extras.textSecondary,
                    )
                    MiniPlayPauseButton(
                        isPlaying = state.isPlaying,
                        onClick = onTogglePlay,
                        accent = extras.accent,
                        onAccent = extras.onAccent,
                    )
                    MiniTransportIcon(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        onClick = onNext,
                        tint = extras.textSecondary,
                    )
                }
                MiniProgressLine(
                    progress = progress,
                    accent = extras.accent,
                    trackColor = extras.hairline,
                )
            }
        }
    }
}

/** 底部内侧进度线：2dp，强调色填充，轨道是 hairline。 */
@Composable
private fun MiniProgressLine(
    progress: Float,
    accent: Color,
    trackColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .padding(horizontal = Spacing.md),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .background(trackColor.copy(alpha = 0.55f)),
        )
        if (progress > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(accent),
            )
        }
    }
}

/** 次级运输控件：无容器图标 + 按下弹簧缩放（与播放页控件同一手感）。 */
@Composable
private fun MiniTransportIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "miniTransportPress",
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 主播放键：34dp 实色渐变圆钮 + 微投影 + 内高光，播放/暂停图标 spring 切换。 */
@Composable
private fun MiniPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    accent: Color,
    onAccent: Color,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "miniPlayPress",
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = BiliElevation.control,
                shape = CircleShape,
                clip = false,
                ambientColor = accent.copy(alpha = 0.35f),
                spotColor = accent.copy(alpha = 0.50f),
            )
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(accent, Color.White, 0.20f),
                        accent,
                        lerp(accent, Color.Black, 0.10f),
                    ),
                ),
            )
            .drawBehind {
                // 内高光环：上缘微亮、下缘微暗，做出实体按键的厚度。
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.30f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.16f),
                        ),
                    ),
                    radius = size.minDimension / 2f - 1.dp.toPx(),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics { contentDescription = if (isPlaying) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (
                    scaleIn(initialScale = 0.7f, animationSpec = BiliMotion.iconSpring()) +
                        fadeIn(animationSpec = tween(durationMillis = 120))
                    ) togetherWith (
                    scaleOut(targetScale = 0.7f, animationSpec = BiliMotion.iconSpring()) +
                        fadeOut(animationSpec = tween(durationMillis = 90))
                    )
            },
            label = "miniPlayPauseIcon",
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
