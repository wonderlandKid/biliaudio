package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.RepeatMode
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.math.roundToLong

/**
 * 触感圆形按钮（现代轻拟物）。
 *
 * 用「上亮下暗的微渐变 + 1px 细边 + 极轻投影」表达实体感；
 * 按下时用 spring 缩到 0.92，给手指真实反馈。不用于所有按钮——只有需要「实体感」的控件才用。
 */
@Composable
fun TactileIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    tint: Color = LocalBiliExtras.current.textSecondary,
    emphasized: Boolean = false,
) {
    val extras = LocalBiliExtras.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "tactilePress",
    )
    val topColor = if (emphasized) lerp(extras.surfaceHigh, extras.accent, 0.22f) else extras.surfaceHigh
    val bottomColor = if (emphasized) lerp(extras.surfaceLow, extras.accent, 0.10f) else extras.surfaceLow
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayerPress(scale)
            .shadow(
                elevation = if (emphasized) BiliElevation.floating else BiliElevation.control,
                shape = CircleShape,
                clip = false,
                ambientColor = extras.shadow,
                spotColor = extras.shadow,
            )
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(0.7.dp, extras.hairlineStrong, CircleShape)
            .clickable(
                enabled = enabled,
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
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

private fun Modifier.graphicsLayerPress(scale: Float): Modifier =
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }

/**
 * 主操作按钮（大号实体感 pill）：专辑详情的「播放全部」、空态主操作等。
 *
 * 与 [TactileIconButton] 形成不同容器层级：主操作用实色渐变 + 投影，次操作用文字/细线。
 */
@Composable
fun BiliPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Rounded.PlayArrow,
    accent: Color = LocalBiliExtras.current.accent,
    onAccent: Color = LocalBiliExtras.current.onAccent,
    enabled: Boolean = true,
) {
    val extras = LocalBiliExtras.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "primaryPress",
    )
    Row(
        modifier = modifier
            .graphicsLayerPress(scale)
            .shadow(
                elevation = BiliElevation.floating,
                shape = RoundedCornerShape(14.dp),
                clip = false,
                ambientColor = accent.copy(alpha = 0.30f),
                spotColor = accent.copy(alpha = 0.45f),
            )
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(accent, Color.White, 0.16f),
                        accent,
                        lerp(accent, Color.Black, 0.10f),
                    ),
                ),
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.lg, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = onAccent,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(Spacing.sm))
        androidx.compose.material3.Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = onAccent,
        )
    }
}

/**
 * 精致进度条（可拖动）。
 *
 * - 4dp 细轨 + 封面取色的渐变填充；
 * - 拖动时滑块放大、出现浅色描边；松手回弹（spring）；
 * - 点击/拖动都直接 seek，触控区域 32dp 高。
 */
@Composable
fun BiliScrubber(
    progress: Float,
    onSeek: (Float) -> Unit,
    onSeekFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalBiliExtras.current.accent,
    accentSecondary: Color = LocalBiliExtras.current.accent,
    enabled: Boolean = true,
) {
    val extras = LocalBiliExtras.current
    val density = LocalDensity.current
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val displayProgress = (dragFraction ?: progress).coerceIn(0f, 1f)
    val thumbScale by animateFloatAsState(
        targetValue = if (dragFraction != null) 1.35f else 1f,
        animationSpec = BiliMotion.settleSpring(),
        label = "scrubberThumb",
    )
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { position ->
                        val fraction = (position.x / size.width).coerceIn(0f, 1f)
                        dragFraction = fraction
                        onSeek(fraction)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragFraction = fraction
                        onSeek(fraction)
                    },
                    onDragEnd = {
                        val fraction = dragFraction
                        dragFraction = null
                        if (fraction != null) onSeekFinished(fraction)
                    },
                    onDragCancel = { dragFraction = null },
                )
            },
    ) {
        val trackHeightPx = with(density) { 3.dp.toPx() }
        val thumbRadiusPx = with(density) { 6.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .drawBehind {
                    val centerY = size.height / 2f
                    val trackTop = centerY - trackHeightPx / 2f
                    val corner = CornerRadius(trackHeightPx / 2f)
                    // 底轨
                    drawRoundRect(
                        color = extras.hairline,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeightPx),
                        cornerRadius = corner,
                    )
                    // 已播放部分：取色渐变
                    val filledWidth = size.width * displayProgress
                    if (filledWidth > 0f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(accentSecondary, accent),
                                startX = 0f,
                                endX = size.width,
                            ),
                            topLeft = Offset(0f, trackTop),
                            size = Size(filledWidth, trackHeightPx),
                            cornerRadius = corner,
                        )
                    }
                    // 滑块：外圈浅色 + 内部强调点 + 轻投影
                    val thumbX = filledWidth.coerceIn(thumbRadiusPx, size.width - thumbRadiusPx)
                    val radius = thumbRadiusPx * thumbScale
                    drawCircle(
                        color = Color.Black.copy(alpha = if (extras.isDark) 0.45f else 0.16f),
                        radius = radius + 1.dp.toPx(),
                        center = Offset(thumbX, centerY + 1.dp.toPx()),
                    )
                    drawCircle(
                        color = extras.surfaceHigh,
                        radius = radius,
                        center = Offset(thumbX, centerY),
                    )
                    drawCircle(
                        color = accent,
                        radius = radius * 0.55f,
                        center = Offset(thumbX, centerY),
                    )
                    drawCircle(
                        color = extras.hairlineStrong,
                        radius = radius,
                        center = Offset(thumbX, centerY),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx()),
                    )
                },
        )
    }
}

/**
 * 播放运输控件（空间层次 + 实质感）：
 *
 * - 主控件：76dp 实体圆形播放键（渐变 + 投影 + 按压回弹，播放/暂停图标 spring 切换）；
 * - 次级：上一首/下一首为无容器图标（大触控区），随机/循环为小号触感圆钮；
 * - 封面取色作为主键的强调色。
 */
@Composable
fun BiliTransportControls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffle: Boolean,
    repeatMode: RepeatMode,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalBiliExtras.current.accent,
    accentSecondary: Color = LocalBiliExtras.current.accentSecondary,
    onAccent: Color = LocalBiliExtras.current.onAccent,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TactileIconButton(
            icon = Icons.Rounded.Shuffle,
            contentDescription = if (shuffle) "关闭随机播放" else "开启随机播放",
            onClick = onToggleShuffle,
            size = 40.dp,
            iconSize = 17.dp,
            tint = if (shuffle) accent else extras.textTertiary,
        )
        TransportSkipButton(
            icon = Icons.Rounded.SkipPrevious,
            contentDescription = "上一首",
            onClick = onPrevious,
        )
        PlayPauseButton(
            isPlaying = isPlaying,
            isLoading = isLoading,
            onClick = onTogglePlay,
            accent = accent,
            accentSecondary = accentSecondary,
            onAccent = onAccent,
        )
        TransportSkipButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = "下一首",
            onClick = onNext,
        )
        TactileIconButton(
            icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = when (repeatMode) {
                RepeatMode.OFF -> "开启列表循环"
                RepeatMode.ALL -> "切换为单曲循环"
                RepeatMode.ONE -> "关闭循环"
            },
            onClick = onCycleRepeat,
            size = 40.dp,
            iconSize = 17.dp,
            tint = if (repeatMode == RepeatMode.OFF) extras.textTertiary else accent,
        )
    }
}

/** 上一首/下一首：无容器的大图标（明确次权重，不与主键抢视觉）。 */
@Composable
private fun TransportSkipButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val extras = LocalBiliExtras.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "skipPress",
    )
    Box(
        modifier = Modifier
            .size(56.dp)
            .graphicsLayerPress(scale)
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
            tint = extras.textPrimary,
            modifier = Modifier.size(32.dp),
        )
    }
}

/** 主播放键：实体圆形设备按键（渐变 + 内外高光 + 投影 + spring 图标切换）。 */
@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    accent: Color,
    accentSecondary: Color,
    onAccent: Color,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = BiliMotion.pressSpring(),
        label = "playPress",
    )
    val extras = LocalBiliExtras.current
    Box(
        modifier = Modifier
            .size(76.dp)
            .graphicsLayerPress(scale)
            .shadow(
                elevation = 22.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = accent.copy(alpha = 0.35f),
                spotColor = accent.copy(alpha = 0.55f),
            )
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(accent, Color.White, 0.26f),
                        accent,
                        lerp(accent, Color.Black, 0.08f),
                    ),
                ),
            )
            .drawBehind {
                // 内高光环：上缘细高光 + 下缘内阴影，做出实体按键的厚度
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.35f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f),
                        ),
                    ),
                    radius = size.minDimension / 2f - 1.dp.toPx(),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics {
                contentDescription = when {
                    isLoading -> "正在缓冲"
                    isPlaying -> "暂停"
                    else -> "播放"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = onAccent,
                strokeWidth = 2.5.dp,
            )
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(initialScale = 0.7f, animationSpec = BiliMotion.iconSpring()) + fadeIn(
                        animationSpec = tween(120),
                    )) togetherWith (
                        scaleOut(targetScale = 0.7f, animationSpec = BiliMotion.iconSpring()) + fadeOut(
                            animationSpec = tween(90),
                        )
                        )
                },
                label = "playPauseIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = onAccent,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}

/**
 * 分页指示器（编辑式细线版本）：当前页为较长的强调线，其余为短细线；可点击。
 */
@Composable
fun BiliPagerIndicator(
    pageCount: Int,
    currentPage: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = LocalBiliExtras.current.accent,
) {
    val extras = LocalBiliExtras.current
    Row(
        modifier = modifier.padding(vertical = Spacing.sm),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val selected = index == currentPage
            val width by animateFloatAsState(
                targetValue = if (selected) 22f else 8f,
                animationSpec = BiliMotion.settleSpring(),
                label = "pagerLineWidth$index",
            )
            val alpha by animateFloatAsState(
                targetValue = if (selected) 1f else 0.35f,
                animationSpec = tween(durationMillis = 220),
                label = "pagerLineAlpha$index",
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = 28.dp, height = 28.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelect(index) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width((width / 3f).dp * 3f)
                        .height(2.dp)
                        .background(
                            color = if (selected) accent.copy(alpha = alpha) else extras.hairlineStrong.copy(alpha = alpha),
                            shape = RoundedCornerShape(1.dp),
                        ),
                )
            }
        }
    }
}

/** 计算进度条拖动：把像素换算为 0..1 并取整到毫秒（供调用方 seek）。 */
internal fun fractionToMs(fraction: Float, durationMs: Long): Long =
    (fraction.coerceIn(0f, 1f) * durationMs).roundToLong().coerceIn(0L, durationMs)
