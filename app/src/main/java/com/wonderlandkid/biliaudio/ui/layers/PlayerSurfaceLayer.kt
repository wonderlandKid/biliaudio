package com.wonderlandkid.biliaudio.ui.layers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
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
 * 播放器唯一卡片：迷你条卡片本身连续长大为播放页；不再有"迷你条淡出+独立页面"。
 *
 * v0.80.0（在用户确认"按图1：同一张卡片长大"后回退 v0.79.0 的 crossfade）：
 * - 卡片边界/圆角从迷你条 rect 连续插值到全屏；
 * - 播放页内容按全屏布局，再由卡片 mask 裁剪；标题/艺术家随卡片一起进入，不再有独立标题 overlay；
 * - 封面由 overlay 连续插值，卡片内绘制；迷你条的曲名/艺术家先原位淡出，播放键留到播放页控制出现；
 * - 迷你条 Haze 背景先原位淡出，让卡片表面接管，而不是整条消失。
 * 见 docs/DECISIONS.md D91。
 */
@Composable
internal fun BoxScope.PlayerSurfaceLayer(
    visible: Boolean,
    playbackController: PlaybackController,
    playerProgress: Float,
    playerPage: Int,
    onPageChanged: (Int) -> Unit,
    miniRect: Rect?,
    miniBottomPadding: Dp,
    screenHeight: Dp,
    statusBarInset: Dp,
    dragModifier: Modifier,
    onClick: () -> Unit,
    onBarBounds: (Rect) -> Unit,
    hazeState: HazeState?,
    onClose: () -> Unit,
) {
    if (!visible) return
    val state by playbackController.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val latestProgress by rememberUpdatedState(playerProgress)
    val hasTrack = state.currentTrack != null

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
    var playerCoverMeasured by remember { mutableStateOf<MeasuredRect?>(null) }
    var coverTargetEverMeasured by remember { mutableStateOf(false) }
    var coverTargetAnomaly by remember { mutableStateOf(false) }
    var sharedCoverShown by remember { mutableStateOf(false) }

    val windowSize = LocalWindowInfo.current.containerSize
    val screenHeightPx =
        if (windowSize.height > 0) windowSize.height.toFloat()
        else with(density) { screenHeight.toPx() }
    val screenWidthPx =
        if (windowSize.width > 0) windowSize.width.toFloat()
        else with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val statusBarInsetPx = with(density) { statusBarInset.toPx() }
    val rect = miniRect

    // 卡片边界：迷你条 rect → 全屏；左右边距同步收平，圆角收平。
    val topPx = if (rect != null) rect.top * (1f - playerProgress) else 0f
    val bottomPx = if (rect != null) {
        rect.bottom + (screenHeightPx - rect.bottom) * playerProgress
    } else {
        0f
    }
    val heightPx = (bottomPx - topPx).coerceAtLeast(1f)
    val shape = RoundedCornerShape(24.dp * (1f - playerProgress))
    val sideInsetPx = if (rect != null) {
        ((screenWidthPx - rect.width) / 2f) * (1f - playerProgress)
    } else {
        0f
    }

    // 底层页面压暗，卡片外的首页保持可见但降低对比。
    if (playerProgress > 0.001f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player - 1f)
                .graphicsLayer { alpha = playerProgress * 0.18f }
                .background(MaterialTheme.colorScheme.scrim),
        )
    }

    // 卡片底：静止时是 Haze 胶囊；开始展开后由这层 surface 接管，播放页背景再叠在上面。
    if (hasTrack && rect != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, topPx.roundToInt()) }
                .height(with(density) { heightPx.toDp() })
                .padding(horizontal = with(density) { sideInsetPx.toDp() })
                .graphicsLayer {
                    alpha = smoothStep(0.005f, 0.10f, playerProgress)
                    this.shape = shape
                    clip = true
                }
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .layer(AppLayer.Player),
        )
    }

    // 播放页：全屏布局 + 随卡片顶边平移 + mask 裁剪。内容始终在卡片内，标题不会再飞出卡片。
    if (playerProgress >= 0.06f) {
        val maskCornerPx = with(density) { 24.dp.toPx() } * (1f - playerProgress)
        val mask = GenericShape { size, _ ->
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = heightPx,
                    radiusX = maskCornerPx,
                    radiusY = maskCornerPx,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = topPx
                    this.shape = mask
                    clip = true
                }
                .layer(AppLayer.Player),
        ) {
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
                    playerCoverMeasured = MeasuredRect(bounds, topPx)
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
                // 页面背景先出现；标题/艺术家/控制在迷你条同名内容完全退场后再淡入，
                // 避免卡片里同时出现两套标题/封面。
                backgroundAlpha = smoothStep(0.06f, 0.22f, playerProgress),
                contentAlpha = smoothStep(0.16f, 0.42f, playerProgress),
                // 过渡中真实封面隐藏，由共享封面覆盖层绘制；p≈1 时交回。
                coverAlpha = if (playerProgress >= 0.9995f) 1f else 0f,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // 卡片描边：独立一层，避免被播放页背景盖住。
    if (hasTrack && rect != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, topPx.roundToInt()) }
                .height(with(density) { heightPx.toDp() })
                .padding(horizontal = with(density) { sideInsetPx.toDp() })
                .graphicsLayer {
                    this.shape = shape
                    clip = true
                }
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
                .layer(AppLayer.Player + 0.8f),
        )
    }

    // 顶部下拉关闭热区：独立常驻组合，避免收起时节点被销毁导致拖拽丢失。
    if (hasTrack) {
        val hotZoneTopPx = if (playerProgress > 0.001f) topPx + statusBarInsetPx else screenHeightPx
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, hotZoneTopPx.roundToInt()) }
                .height(112.dp)
                .layer(AppLayer.Player + 2f)
                .then(dragModifier),
        )
    }

    // 迷你条：卡片内容留在卡片内；Haze 背景先淡出，曲名/艺术家随播放页同名内容出现而淡出，
    // 播放键留到播放页底部控制出现。层级放在播放页之上，才能看见"同一张卡片里的控制"。
    MiniPlayerBar(
        state = state,
        onClick = onClick,
        onTogglePlay = { playbackController.togglePlayPause() },
        onPrevious = { playbackController.previous() },
        onNext = { playbackController.next() },
        hazeState = hazeState,
        backgroundAlpha = 1f - smoothStep(0.02f, 0.15f, playerProgress),
        labelsAlpha = 1f - smoothStep(0.02f, 0.12f, playerProgress),
        coverAlpha = 1f - smoothStep(0f, 0.01f, playerProgress),
        controlsAlpha = 1f - smoothStep(0.88f, 1f, playerProgress),
        dragModifier = dragModifier,
        onBarBounds = onBarBounds,
        onCoverBounds = { miniCoverRect = it },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .layer(
                if (playerProgress < 0.90f) AppLayer.Player + 0.6f else AppLayer.MiniPlayer,
            )
            .padding(bottom = miniBottomPadding),
    )

    // 共享封面：卡片内从迷你封面连续插值到播放页封面；真实封面最后一帧才显示。
    val sharingCover = hasTrack && playerProgress > 0.001f && playerProgress < 0.9995f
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
    if (hasTrack && playerPage == 0 && sourceCover != null) {
        val targetCover = playerCoverMeasured
            ?.takeIf { it.rect.width > 1f && it.rect.height > 1f }
            ?.let { it.rect.translate(0f, -it.topOffset) }
        val morph = ((playerProgress - 0.06f) / 0.94f).coerceIn(0f, 1f)
        val coverRect = lerpRect(sourceCover, targetCover ?: sourceCover, morph)
        val cornerPx = with(density) { 24.dp.toPx() } * (1f - playerProgress)
        val overlayShape = GenericShape { size, _ ->
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = topPx,
                    right = size.width,
                    bottom = bottomPx,
                    radiusX = cornerPx,
                    radiusY = cornerPx,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player + 1f)
                .graphicsLayer {
                    alpha = if (sharingCover) 1f else 0f
                    this.shape = overlayShape
                    clip = true
                },
        ) {
            val requestPx =
                (playerCoverMeasured?.rect?.width ?: 1280f).roundToInt().coerceIn(720, 1536)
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
                cornerRadius = (16f + 16f * morph).dp,
            )
        }
    }
}

private data class MeasuredRect(val rect: Rect, val topOffset: Float)
