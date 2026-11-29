package com.wonderlandkid.biliaudio.ui.layers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.MiniPlayerBar
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.diagNumber
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.diagRect
import com.wonderlandkid.biliaudio.ui.player.NowPlayingScreen
import com.wonderlandkid.biliaudio.util.Diag
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

/**
 * 播放器 chrome：迷你条原地渐隐，播放页独立原地淡入，只有封面做共享元素 hero。
 *
 * 这是 v0.79.0 按用户明确要求回退 v0.78 曲名/表面连续方案后的实现：
 * - 迷你条不位移、不拉伸，整条原地淡出；
 * - 播放页是独立全屏页面，在最终布局原地淡入（文字不参与位移动画）；
 * - 封面由 overlay 从迷你封面连续插值到播放页封面，层级最高，最后一帧交给真实封面。
 * 见 docs/DECISIONS.md D90。
 */
@Composable
internal fun BoxScope.PlayerSurfaceLayer(
    visible: Boolean,
    playbackController: PlaybackController,
    playerProgress: Float,
    playerPage: Int,
    onPageChanged: (Int) -> Unit,
    miniBottomPadding: Dp,
    screenHeight: Dp,
    statusBarInset: Dp,
    dragModifier: Modifier,
    onClick: () -> Unit,
    hazeState: HazeState?,
    onClose: () -> Unit,
) {
    if (!visible) return
    val state by playbackController.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val latestProgress by rememberUpdatedState(playerProgress)
    val hasTrack = state.currentTrack != null

    // 维测：播放器 chrome 层进入/退出组合。
    DisposableEffect(Unit) {
        Diag.log(
            DiagTag.SURFACE,
            "layer ENTER hasTrack=$hasTrack progress=${diagProgress(playerProgress)}",
        )
        onDispose {
            Diag.log(DiagTag.SURFACE, "layer EXIT progress=${diagProgress(latestProgress)}")
        }
    }

    var miniCoverRect by remember { mutableStateOf<Rect?>(null) }
    var playerCoverMeasured by remember { mutableStateOf<Rect?>(null) }
    var coverTargetEverMeasured by remember { mutableStateOf(false) }
    var coverTargetAnomaly by remember { mutableStateOf(false) }
    var sharedCoverShown by remember { mutableStateOf(false) }

    val windowSize = LocalWindowInfo.current.containerSize
    val screenHeightPx =
        if (windowSize.height > 0) windowSize.height.toFloat()
        else with(density) { screenHeight.toPx() }
    val statusBarInsetPx = with(density) { statusBarInset.toPx() }

    // 背景先出现（页面独立），文字/控件在最终位置后淡入；迷你条原地淡出；封面 hero 走完全程。
    val pageBackgroundAlpha = smoothStep(0.02f, 0.45f, playerProgress)
    val pageContentAlpha = smoothStep(0.10f, 0.85f, playerProgress)
    val miniAlpha = 1f - smoothStep(0f, 0.50f, playerProgress)
    val coverMorph = smoothStep(0.02f, 0.98f, playerProgress)
    val coverDone = playerProgress >= 0.98f

    // 播放页独立全屏页面，固定布局原地淡入；p<0.06 不组合，避免透明全屏页挡住迷你条点击。
    if (hasTrack && playerProgress >= 0.06f) {
        DisposableEffect(Unit) {
            Diag.log(
                DiagTag.SURFACE,
                "player content ENTER progress=${diagProgress(playerProgress)}",
            )
            onDispose {
                Diag.log(
                    DiagTag.SURFACE,
                    "player content EXIT progress=${diagProgress(latestProgress)}",
                )
            }
        }
        BackHandler(enabled = playerProgress > 0.01f) { onClose() }
        NowPlayingScreen(
            initialPage = playerPage,
            onPageChanged = onPageChanged,
            onCoverBounds = { bounds ->
                playerCoverMeasured = bounds
                val w = bounds.width
                val h = bounds.height
                val pending = w <= 1f || h <= 1f
                val anomaly = !pending &&
                    kotlin.math.abs(w - h) > (h * 0.02f).coerceAtLeast(2f)
                if (!coverTargetEverMeasured) {
                    coverTargetEverMeasured = true
                    Diag.log(
                        DiagTag.SURFACE,
                        "cover target first=${bounds.diagRect()} " +
                            "progress=${diagProgress(playerProgress)}",
                    )
                } else if (anomaly != coverTargetAnomaly) {
                    Diag.log(
                        DiagTag.SURFACE,
                        "cover target ${if (anomaly) "ANOMALY" else "OK"} " +
                            "rect=${bounds.diagRect()} " +
                            "aspect=${if (h > 1f) diagNumber(w / h) else "?"} " +
                            "progress=${diagProgress(playerProgress)}",
                    )
                }
                coverTargetAnomaly = anomaly
            },
            // 真实封面只在共享封面抵达目标的最后一帧出现；两者位置/尺寸/圆角一致，切换无感。
            coverAlpha = if (coverDone) 1f else 0f,
            backgroundAlpha = pageBackgroundAlpha,
            contentAlpha = pageContentAlpha,
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player),
        )
    }

    // 顶部下拉关闭热区：独立常驻组合，避免收起时节点被销毁后拖拽丢失。
    // 收起态移到屏幕外，不拦截迷你条点击；展开后从状态栏下方开始。
    if (hasTrack) {
        val hotZoneTopPx = if (playerProgress > 0.001f) statusBarInsetPx else screenHeightPx
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, hotZoneTopPx.roundToInt()) }
                .height(112.dp)
                .layer(AppLayer.Player + 2f)
                .then(dragModifier),
        )
    }

    // 迷你条：位置完全不动，整条（含 Haze/内容）原地淡出；始终保留组合以维持拖拽 pointerInput。
    MiniPlayerBar(
        state = state,
        onClick = onClick,
        onTogglePlay = { playbackController.togglePlayPause() },
        onPrevious = { playbackController.previous() },
        onNext = { playbackController.next() },
        hazeState = hazeState,
        dragModifier = dragModifier,
        onCoverBounds = { miniCoverRect = it },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .layer(AppLayer.MiniPlayer)
            .padding(bottom = miniBottomPadding)
            .graphicsLayer { alpha = miniAlpha },
    )

    // 共享封面：过渡中只由 overlay 绘制，层级最高（播放页/标题/迷你条都在其下）；
    // 页面不移动，因此目标 rect 就是播放页最终 rect，不需要 translation 修正。
    val sharingCover = hasTrack && playerProgress > 0.001f && !coverDone
    LaunchedEffect(sharingCover) {
        if (sharingCover) {
            sharedCoverShown = true
            Diag.log(
                DiagTag.SURFACE,
                "shared cover SHOW progress=${diagProgress(playerProgress)} page=$playerPage",
            )
        } else if (sharedCoverShown) {
            Diag.log(
                DiagTag.SURFACE,
                "shared cover HIDE progress=${diagProgress(playerProgress)} page=$playerPage",
            )
        }
    }
    val sourceCover = miniCoverRect
    val targetCover = playerCoverMeasured
        ?.takeIf { it.width > 1f && it.height > 1f }
    val coverRect = sourceCover?.let { lerpRect(it, targetCover ?: it, coverMorph) }
    if (hasTrack && playerPage == 0 && sourceCover != null && coverRect != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player + 1f)
                .graphicsLayer { alpha = if (sharingCover) 1f else 0f },
        ) {
            // 固定解码尺寸：容器逐帧变化时 Coil 不能按动画尺寸反复解码，否则封面会糊/像重影。
            val requestPx =
                (playerCoverMeasured?.width ?: 1280f).roundToInt().coerceIn(720, 1536)
            CoverImage(
                url = state.queue.getOrNull(state.currentIndex)?.coverModel(),
                requestSizePx = requestPx,
                showPlaceholder = false,
                modifier = Modifier
                    .offset { IntOffset(coverRect.left.roundToInt(), coverRect.top.roundToInt()) }
                    .size(
                        with(density) { coverRect.width.toDp() },
                        with(density) { coverRect.height.toDp() },
                    ),
                cornerRadius = (16f + 16f * coverMorph).dp,
            )
        }
    }
}
