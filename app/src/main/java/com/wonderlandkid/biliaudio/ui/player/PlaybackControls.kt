package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toPath
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import com.wonderlandkid.biliaudio.player.PlaybackMode
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.rememberBiliPressIndication
import kotlin.math.roundToInt

internal val CompactControlSize = 48.dp
internal val ExpandedPlayControlSize = 80.dp

@Composable
internal fun ControlsRow(
    state: PlaybackState,
    reflow: Float,
    extrasAlpha: Float,
    interactive: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val mode = state.playbackMode
    val morphProgress by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0f,
        animationSpec = tween(BiliMotion.PlayShapeMorphMs, easing = BiliMotion.Emphasized),
        label = "playShapeMorph",
    )
    val modeButtonSize = 48.dp
    val skipSize = lerp(CompactControlSize, 52.dp, reflow)
    val skipIconSize = lerp(24.dp, 36.dp, reflow)
    val playSize = lerp(40.dp, ExpandedPlayControlSize, reflow)
    val playTouchSize = maxOf(CompactControlSize, playSize)
    val playShape = if (reflow == 0f) CircleShape else playButtonShape(morphProgress * reflow)
    val playLabel = if (state.isPlaying) "暂停" else "播放"
    val playIndication = rememberBiliPressIndication(colors.onPrimary)
    val skipTint = colors.onSurface.copy(alpha = lerp(0.86f, 1f, reflow))

    Layout(
        modifier = modifier,
        content = {
            IconButton(
                onClick = onCyclePlaybackMode,
                enabled = interactive && extrasAlpha == 1f,
                modifier = Modifier.size(modeButtonSize).graphicsLayer { alpha = extrasAlpha },
            ) {
                Icon(
                    imageVector = modeIcon(mode),
                    contentDescription = "播放模式：${modeLabel(mode)}（点击切换）",
                    tint = if (mode == PlaybackMode.SEQUENTIAL) colors.onSurfaceVariant else colors.primary,
                )
            }
            IconButton(onClick = onPrevious, enabled = interactive, modifier = Modifier.size(skipSize)) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "上一首",
                    tint = skipTint,
                    modifier = Modifier.size(skipIconSize),
                )
            }
            Box(
                modifier = Modifier
                    .size(playTouchSize)
                    .clip(playShape)
                    .clickable(
                        interactionSource = null,
                        indication = playIndication,
                        enabled = interactive,
                        role = Role.Button,
                        onClick = onTogglePlay,
                    )
                    .semantics {
                        contentDescription = playLabel
                        if (state.isLoading) stateDescription = "正在加载"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(playSize)
                        .background(colors.primary, playShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isLoading && reflow == 1f) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = colors.onPrimary,
                            strokeWidth = 3.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(lerp(24.dp, 40.dp, reflow)),
                        )
                    }
                }
            }
            IconButton(onClick = onNext, enabled = interactive, modifier = Modifier.size(skipSize)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "下一首",
                    tint = skipTint,
                    modifier = Modifier.size(skipIconSize),
                )
            }
            IconButton(
                onClick = onOpenPlaylist,
                enabled = interactive && extrasAlpha == 1f,
                modifier = Modifier.size(modeButtonSize).graphicsLayer { alpha = extrasAlpha },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = "当前队列",
                    tint = colors.onSurfaceVariant,
                )
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val fullPadding = Spacing.lg.roundToPx()
        val desiredWidths = listOf(modeButtonSize, skipSize, playTouchSize, skipSize, modeButtonSize)
            .map { it.roundToPx() }
        val available = (width - 2 * fullPadding).coerceAtLeast(0)
        val sizeFraction = (available.toFloat() / desiredWidths.sum().coerceAtLeast(1)).coerceAtMost(1f)
        val buttons = measurables.mapIndexed { index, button ->
            button.measure(
                Constraints(
                    maxWidth = (desiredWidths[index] * sizeFraction).toInt(),
                    maxHeight = constraints.maxHeight,
                ),
            )
        }
        val height = buttons.maxOf { it.height }
        val compactSize = CompactControlSize.roundToPx()
        val compactStart = width - Spacing.sm.roundToPx() - compactSize * 3
        val gap = (width - 2 * fullPadding - buttons.sumOf { it.width })
            .coerceAtLeast(0).toFloat() / (buttons.size + 1)

        layout(width, height) {
            var fullX = fullPadding + gap
            buttons.forEachIndexed { index, button ->
                val compactX = compactStart + (index - 1) * compactSize + (compactSize - button.width) / 2
                val extra = index == 0 || index == buttons.lastIndex
                if (!extra || extrasAlpha > 0f) {
                    val x = if (extra) fullX.roundToInt() else lerp(compactX, fullX.roundToInt(), reflow)
                    button.placeRelative(x, (height - button.height) / 2)
                }
                fullX += button.width + gap
            }
        }
    }
}

internal fun modeIcon(mode: PlaybackMode) = when (mode) {
    PlaybackMode.SHUFFLE -> Icons.Rounded.Shuffle
    PlaybackMode.SEQUENTIAL -> Icons.AutoMirrored.Rounded.PlaylistPlay
    PlaybackMode.LOOP_ALL -> Icons.Rounded.Repeat
    PlaybackMode.LOOP_ONE -> Icons.Rounded.RepeatOne
}

internal fun modeLabel(mode: PlaybackMode): String = when (mode) {
    PlaybackMode.SHUFFLE -> "随机播放"
    PlaybackMode.SEQUENTIAL -> "顺序播放"
    PlaybackMode.LOOP_ALL -> "列表循环"
    PlaybackMode.LOOP_ONE -> "单曲循环"
}

/**
 * 播放键形状：在 [MaterialShapes] 的圆形与饼干形之间插值（进度 0=圆、1=饼干）。
 *
 * `Morph.toPath` 给出的是多边形自身坐标系，这里按 view size 等比缩放并居中。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun playButtonShape(progress: Float): Shape {
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    return remember(progress) {
        object : Shape {
            override fun createOutline(
                size: Size,
                layoutDirection: LayoutDirection,
                density: Density,
            ): Outline {
                val path = morph.toPath(progress)
                val bounds: Rect = path.getBounds()
                if (bounds.width <= 0f || bounds.height <= 0f) {
                    return Outline.Generic(path)
                }
                val scale = minOf(size.width / bounds.width, size.height / bounds.height)
                path.transform(
                    Matrix().apply {
                        translate(size.width / 2f, size.height / 2f)
                        scale(scale, scale)
                        translate(-bounds.center.x, -bounds.center.y)
                    },
                )
                return Outline.Generic(path)
            }
        }
    }
}
