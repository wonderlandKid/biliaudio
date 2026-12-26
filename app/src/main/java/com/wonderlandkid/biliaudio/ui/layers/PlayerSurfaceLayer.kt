package com.wonderlandkid.biliaudio.ui.layers

import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.navigation.PlayerSurfaceState
import com.wonderlandkid.biliaudio.ui.navigation.playerDrag
import com.wonderlandkid.biliaudio.ui.player.NowPlayingScreen
import com.wonderlandkid.biliaudio.player.PlaybackHighlight
import com.wonderlandkid.biliaudio.ui.player.PlayerPage
import com.wonderlandkid.biliaudio.ui.player.PlayerViewport
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/** 卡片边界同时约束材质、播放器布局与触控区域。见 docs/DECISIONS.md D92。 */
@Composable
internal fun PlayerSurfaceLayer(
    surface: PlayerSurfaceState,
    visible: Boolean,
    playback: PlaybackHighlight,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    miniBottomPadding: Dp,
    statusBarInset: Dp,
    bottomInset: Dp,
    hazeState: HazeState,
) {
    // 即使路由暂时隐藏播放器也要保留当前页。
    var playerPage by rememberSaveable { mutableStateOf(PlayerPage.Cover) }
    val playerProgress = surface.progress
    val dragModifier = Modifier.playerDrag(surface = surface, page = playerPage)
    val compactDragModifier = if (playerProgress < 1f || surface.dragging) dragModifier else Modifier
    if (!visible) return
    val onClick = { surface.animateTo(true, source = "click") }
    val onClose = { surface.animateTo(false, source = "back") }

    val compact = playerProgress == 0f
    val expanded = playerProgress == 1f
    LaunchedEffect(compact, expanded) {
        val phase = when {
            compact -> "compact"
            expanded -> "expanded"
            else -> "moving"
        }
        Diag.log(
            DiagTag.SURFACE,
            "card phase=$phase progress=${diagProgress(playerProgress)} page=$playerPage coverPath=endpoints",
        )
    }

    val safeInsets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().layer(AppLayer.Player)) {
        val availableWidth = maxWidth
        val safeStart = safeInsets.calculateStartPadding(direction)
        val safeEnd = safeInsets.calculateEndPadding(direction)
        val expandedContentSize = DpSize((maxWidth - safeStart - safeEnd).coerceAtLeast(0.dp), maxHeight)
        val density = LocalDensity.current
        val typography = MaterialTheme.typography
        val labelHeight = with(density) {
            typography.titleMedium.lineHeight.toDp() + typography.bodySmall.lineHeight.toDp()
        }
        val miniHeight = (maxOf(BiliLayout.listCoverSize, labelHeight) + BiliLayout.groupItemVertical * 2)
            .coerceAtMost(maxHeight)
        val miniTop = (maxHeight - miniBottomPadding - Spacing.xs - miniHeight).coerceAtLeast(0.dp)
        val dragTravel = if (miniTop > 0.dp) miniTop else maxHeight
        LaunchedEffect(dragTravel, density) {
            surface.dragTravelPx = with(density) { dragTravel.toPx() }
        }
        val miniInset = Spacing.md.coerceAtMost(maxWidth / 2)
        val compactContentSize = DpSize(maxWidth - miniInset * 2, miniHeight)
        val inset = lerp(miniInset, 0.dp, playerProgress)
        val top = lerp(miniTop, 0.dp, playerProgress)
        val height = lerp(miniHeight, maxHeight, playerProgress)
        val shape = RoundedCornerShape(lerp(Dimens.cardCorner, 0.dp, playerProgress))
        val colors = MaterialTheme.colorScheme
        if (!compact) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim.copy(alpha = playerProgress * 0.18f)),
            )
        }

        AnimatedVisibility(
            visible = playback.trackId != null || !compact,
            enter = slideInVertically(
                animationSpec = tween(BiliMotion.MiniPlayerEnterMs, easing = BiliMotion.EmphasizedDecelerate),
            ) { it / 2 } + fadeIn(tween(BiliMotion.MiniPlayerEnterMs, easing = BiliMotion.EmphasizedDecelerate)),
            exit = slideOutVertically(
                animationSpec = tween(BiliMotion.MiniPlayerExitMs, easing = BiliMotion.EmphasizedAccelerate),
            ) { it / 2 } + fadeOut(tween(BiliMotion.MiniPlayerExitMs, easing = BiliMotion.EmphasizedAccelerate)),
            modifier = Modifier.absoluteOffset(inset, top),
        ) {
            Box(
                Modifier
                    .size(availableWidth - inset * 2, height)
                    .clip(shape)
                    .then(compactDragModifier)
                    .then(if (compact) Modifier.clickable(onClick = onClick) else Modifier),
            ) {
                PlayerBackdrop(hazeState, playerProgress, playback.isPlaying)
                BackHandler(enabled = !compact) { onClose() }
                NowPlayingScreen(
                    progress = playerProgress,
                    initialPage = playerPage,
                    onPageChanged = { playerPage = it },
                    viewport = PlayerViewport(
                        headingDrag = dragModifier,
                        onOpenArtist = onOpenArtist,
                        onOpenAlbum = onOpenAlbum,
                        compactContentSize = compactContentSize,
                        expandedContentSize = expandedContentSize,
                        statusBarInset = statusBarInset,
                        bottomInset = bottomInset,
                        coverRequestPx = with(density) { availableWidth.roundToPx().coerceIn(720, 1536) },
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = safeStart * playerProgress,
                            end = safeEnd * playerProgress,
                        ),
                )
                if (!expanded) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .border(1.dp, colors.onSurface.copy(alpha = 0.06f * (1f - playerProgress)), shape),
                    )
                }
            }
        }

    }
}

@Composable
private fun BoxScope.PlayerBackdrop(hazeState: HazeState, playerProgress: Float, isPlaying: Boolean) {
    val colors = MaterialTheme.colorScheme
    val opaque = smoothStep(0f, 0.025f, playerProgress)
    val surfaceTop = lerp(colors.surface, colors.primary, 0.11f)
    val surfaceMiddle = lerp(colors.surface, colors.primary, 0.055f)

    if (opaque < 1f) {
        CompactPlayerBackdrop(
            hazeState = hazeState,
            modifier = Modifier.matchParentSize(),
        )
    }
    if (playerProgress > 0f) {
        Box(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        0f to lerp(colors.surfaceContainer, surfaceTop, playerProgress),
                        0.45f to lerp(colors.surfaceContainer, surfaceMiddle, playerProgress),
                        1f to lerp(colors.surfaceContainer, colors.surface, playerProgress),
                    )
                    onDrawBehind { drawRect(brush, alpha = opaque) }
                },
        )
    }
    PlayerGlow(
        isMoving = isPlaying && playerProgress == 1f,
        opacity = smoothStep(0.8f, 1f, playerProgress),
        modifier = Modifier.matchParentSize(),
    )
}

@Composable
private fun CompactPlayerBackdrop(hazeState: HazeState, modifier: Modifier) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    val blurStyle = remember(container) {
        HazeBlurStyle {
            blurRadius(36.dp)
            backgroundColor(container.copy(alpha = 0.16f))
            colorEffects(listOf(HazeColorEffect.tint(container.copy(alpha = 0.22f), BlendMode.SrcOver)))
            fallbackColorEffect(HazeColorEffect.tint(container.copy(alpha = 0.90f), BlendMode.SrcOver))
            noiseFactor(0.05f)
            alpha(1f)
        }
    }
    val backdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.hazeBlur(
            input = HazeInput.Sources(hazeState),
            style = blurStyle,
            performanceMode = HazePerformanceMode.Balanced,
        )
    } else {
        Modifier.background(container.copy(alpha = 0.94f))
    }
    Box(modifier.then(backdrop))
}
