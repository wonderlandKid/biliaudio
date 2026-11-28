package com.wonderlandkid.biliaudio.ui.layers

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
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
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.util.Diag
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

/**
 * 播放器唯一表面：迷你条与播放页是同一个 surface，progress（0..1）连续控制边界与收放动画。
 * 原理见 docs/MOTION.md；v0.57.0 的进场/手势修复见 docs/DECISIONS.md。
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
    // 维测：dispose 回调里读不到最新参数，用 rememberUpdatedState 取当帧 progress。
    val latestProgress by rememberUpdatedState(playerProgress)

    // 维测：播放器表面层进入/退出组合（排查「迷你条突然出现/消失、层被销毁导致手势丢失」）。
    DisposableEffect(Unit) {
        Diag.log(
            DiagTag.SURFACE,
            "layer ENTER hasTrack=${state.currentTrack != null} progress=${diagProgress(playerProgress)}",
        )
        onDispose {
            Diag.log(DiagTag.SURFACE, "layer EXIT progress=${diagProgress(latestProgress)}")
        }
    }

    var miniCoverRect by remember { mutableStateOf<Rect?>(null) }
    var playerCoverMeasured by remember { mutableStateOf<MeasuredRect?>(null) }
    var coverTargetEverMeasured by remember { mutableStateOf(false) }
    var coverTargetAnomaly by remember { mutableStateOf(false) }
    // 曲名共享元素：两端各自测量，插值由本层完成（v0.78 Step 1）。
    var miniTitleRect by remember { mutableStateOf<Rect?>(null) }
    var playerTitleMeasured by remember { mutableStateOf<MeasuredRect?>(null) }
    var titleTargetEverMeasured by remember { mutableStateOf(false) }
    var sharedTitleShown by remember { mutableStateOf(false) }

    val hasTrack = state.currentTrack != null
    // 从「无播放」进入迷你条时，整块 surface + 迷你条一起从下方淡入；停止播放时反向淡出。
    // key 必须是「是否正在播放」而不是层首次组合：专辑页/根 Tab 上本层一直存在，
    // 若在层组合时播放进场动画，等真正开始播放时动画早已结束，迷你条就会突然出现。
    val appear = remember { Animatable(if (hasTrack) 1f else 0f) }
    LaunchedEffect(hasTrack) {
        val target = if (hasTrack) 1f else 0f
        // 已经是目标值（例如首次组合时会话本来就无播放）就不做无意义的动画/日志。
        if (kotlin.math.abs(appear.value - target) < 0.001f) return@LaunchedEffect
        val durationMs =
            if (hasTrack) BiliMotion.MiniPlayerEnterMs else BiliMotion.MiniPlayerExitMs
        // 维测：进场/退场动画起止（每次开始/停止播放各一条，不会刷屏）。
        Diag.log(
            DiagTag.SURFACE,
            "appear ${if (hasTrack) "ENTER" else "EXIT"} from=${diagProgress(appear.value)} " +
                "duration=${durationMs}ms",
        )
        appear.animateTo(
            targetValue = if (hasTrack) 1f else 0f,
            animationSpec = tween(
                durationMillis = durationMs,
                easing = if (hasTrack) BiliMotion.EmphasizedDecelerate else BiliMotion.EmphasizedAccelerate,
            ),
        )
        Diag.log(
            DiagTag.SURFACE,
            "appear done value=${diagProgress(appear.value)} hasTrack=$hasTrack",
        )
    }

    // v0.59.0：必须用「真实窗口像素尺寸」而不是 LocalConfiguration.screenWidthDp（整数 dp 取整后
    // 会差 1~2px）。表面背景比迷你条胶囊宽 1~2px 时，圆角处会露出 surfaceContainer 色块
    // （浅色主题下看起来就是胶囊外接矩形有一层白底）。容器未测量时回退旧值。
    val windowSize = LocalWindowInfo.current.containerSize
    val screenHeightPx =
        if (windowSize.height > 0) windowSize.height.toFloat() else with(density) { screenHeight.toPx() }
    val screenWidthPx =
        if (windowSize.width > 0) windowSize.width.toFloat()
        else with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val statusBarInsetPx = with(density) { statusBarInset.toPx() }
    val rect = miniRect

    // 迷你条实际 rect（窗口坐标）→ 当前 surface 边界；p=1 时顶到 0，底到屏幕底。
    val topPx = if (rect != null) rect.top * (1f - playerProgress) else 0f
    val bottomPx = if (rect != null) rect.bottom + (screenHeightPx - rect.bottom) * playerProgress else 0f
    val heightPx = (bottomPx - topPx).coerceAtLeast(1f)
    val shape = RoundedCornerShape(24.dp * (1f - playerProgress))

    // 底层页面压暗（仅播放页展开后）
    if (playerProgress > 0.001f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player - 1f)
                .graphicsLayer { alpha = playerProgress * 0.18f }
                .background(MaterialTheme.colorScheme.scrim),
        )
    }

    // 唯一 surface 的背景：迷你条时就是那张卡片，展开后就是全屏背景。
    // 只有「已经在播放且量到迷你条位置」时才绘制，避免无播放时闪出一块空卡片。
    if (hasTrack && rect != null) {
        // p=0 时 surface 左右边界要贴齐迷你条卡片（迷你条两侧各有 Spacing.md 的内边距），
        // 否则收起态会在迷你条左右露出一截「翅膀」；展开过程中平滑过渡到全屏宽。
        val sideInsetPx = ((screenWidthPx - rect.width) / 2f) * (1f - playerProgress)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, topPx.roundToInt()) }
                .height(with(density) { heightPx.toDp() })
                .padding(horizontal = with(density) { sideInsetPx.toDp() })
                .graphicsLayer {
                    // 静止迷你条（p=0）时不画表面背景：胶囊自身是 Haze 玻璃，外接矩形应保持透明。
                    // 开始拖动后表面背景才淡入，和迷你条内容淡出/胶囊转为不透明同步，作为展开中的卡片底。
                    // v0.59.3：表面背景淡入/淡出区间从 1% 放宽到 6%，和迷你条材质切换错开，
                    // 收起最后一段是「表面卡片渐隐 + 毛玻璃逐渐透出页面内容」的渐变，而不是不透明→模糊突变。
                    // v0.68.0：毛玻璃→不透明卡片原本在 6% 进度内完成，慢拖时有突兀切换；拉长到 35%。
                    alpha = appear.value * smoothStep(0.03f, 0.35f, playerProgress)
                    this.shape = shape
                    clip = true
                }
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .layer(if (playerProgress >= 0.06f) AppLayer.Player else AppLayer.MiniPlayer),
        )
    }

    // 播放页内容始终按“全屏尺寸”布局，再由 mask 裁剪到当前 surface 边界。
    // 不把内容放进高度变化的 surface，避免内部 Layout 约束变化导致标题/封面错位。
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
            // 维测：播放页内容按 progress>=0.06 组合/销毁（手势节点生命周期、卡死问题的关键阈值）。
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
                    // 维测：共享封面目标必须是正方形。v0.57.0 修复的形变问题就是目标被窗口裁剪成
                    // 896x50 这类扁矩形导致；这里在「健康↔异常」跃迁时记录，不会每帧刷屏。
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
                onTitleBounds = { bounds ->
                    // 与封面一样：boundsInWindow 默认裁到窗口，展开早期播放页标题在屏幕外时
                    // 会被量成扁矩形；共享元素必须用不裁剪的窗口坐标（v0.57.0 约束）。
                    playerTitleMeasured = MeasuredRect(bounds, topPx)
                    if (!titleTargetEverMeasured) {
                        titleTargetEverMeasured = true
                        Diag.log(
                            DiagTag.SURFACE,
                            "title target first=${bounds.diagRect()} " +
                                "progress=${diagProgress(playerProgress)}",
                        )
                    }
                },
                // v0.78.1：sharedElementsAlpha 仍管 artist/播放键（让它们保持原来的 55%→92% 节奏）；
                // 真实曲名单独走 titleAlpha，90%→98% 在 MorphingTitle 背后淡入，避免 p≈0.9 时
                // artist/中央播放键被连带拖到 90% 才出现。
                sharedElementsAlpha = 1f,
                titleAlpha = smoothStep(0.90f, 0.98f, playerProgress),
                // v0.59.1：播放页真实封面只在完全展开时出现；过渡中由共享封面 overlay 绘制，
                // 两者在 p=1 时位置/尺寸/圆角完全一致，所以切换无感，不再出现「重影」。
                coverAlpha = if (playerProgress >= 0.9995f) 1f else 0f,
                contentAlpha = smoothStep(0.55f, 0.92f, playerProgress),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // 顶部下拉关闭热区：独立于播放页内容常驻组合，避免收起过程中（p 越过 0.06）节点被销毁，
    // 导致进行中的拖拽手势被取消、onDragStopped 丢失、进度卡在中间值。
    // 收起态（p≈0）时移到屏幕外，保证不拦截迷你条自身的点击/拖拽。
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

    // 迷你条内容：它只在 p<10% 可见，但始终保留组合以维持拖拽 pointerInput。
    // 注意这里只能有一个稳定的调用点：不能在 rect 未测量时走另一条分支再渲染一个实例，
    // 否则实例切换会中止 MiniPlayerBar 内部 AnimatedVisibility 的进场动画。
    MiniPlayerBar(
        state = state,
        onClick = onClick,
        onTogglePlay = { playbackController.togglePlayPause() },
        onPrevious = { playbackController.previous() },
        onNext = { playbackController.next() },
        hazeState = hazeState,
        // v0.78：迷你条内容在 2% 内让位给共享曲名 overlay；原来拖到 22% 才淡完，
        // 和播放页 55% 才出现之间是一段空窗，标题看起来「消失又回来」。
        contentAlpha = 1f - smoothStep(0f, 0.02f, playerProgress),
        dragModifier = dragModifier,
        onBarBounds = onBarBounds,
        onCoverBounds = { miniCoverRect = it },
        onTitleBounds = { miniTitleRect = it },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .layer(if (playerProgress >= 0.06f) AppLayer.MiniPlayer else AppLayer.MiniPlayer + 1f)
            .padding(bottom = miniBottomPadding),
    )

    // ---- 迷你条 → 播放页：共享封面 + 曲名（v0.78 Step 1）----
    // 封面：v0.59.1 起过渡中只由 overlay 绘制（不透明），真实封面只在完全展开时出现；
    // 以前真实封面在 94%→99.5% 交叉淡入，但两者位置/尺寸/圆角不同 → 出现「重影/双封面」。
    // 曲名：两端测量 rect 后逐帧插值（字号/字重/颜色同步插值），见文件末尾 MorphingTitle。
    val sharingCover = hasTrack && playerProgress > 0.001f && playerProgress < 0.9995f
    // 维测：共享封面 overlay 显隐（排查「封面飞错位置/没有共享元素」）。
    // 首次组合时不记 HIDE（本来就没显示），避免每次进入播放器表面都多一条噪音。
    var sharedCoverShown by remember { mutableStateOf(false) }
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
    // 关键：只要在播放且当前是封面页，共享封面 overlay 就保持组合（透明度由共享进度控制）。
    // 以前 overlay 只在开始拖动/展开时才进入组合，此时 Coil 才发起加载，第一帧会先画
    // surfaceVariant 占位方块，而迷你条自己的封面正在淡出 → 拖动开始时「封面先消失、再出现
    // 一个新的取代」，中间闪一下。提前组合后图片在拖动前就加载完成，跟手第一帧即连续。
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
                    // 不在共享过程中时 alpha=0：overlay 仍然留在组合里预热 Coil 图片。
                    alpha = if (sharingCover) 1f else 0f
                    this.shape = overlayShape
                    clip = true
                },
        ) {
            // 共享封面 overlay 的容器尺寸逐帧变化：必须用固定解码尺寸，
            // 否则 Coil 会按动画中的尺寸反复解码，拖动过程中容易停在低清位图（封面发糊/像重影）。
            // 取播放页真实封面的目标像素尺寸（还没量到时用 1280），确保放大到全尺寸时依然清晰。
            val requestPx = (playerCoverMeasured?.rect?.width ?: 1280f).roundToInt().coerceIn(720, 1536)
            CoverImage(
                url = state.queue.getOrNull(state.currentIndex)?.coverModel(),
                requestSizePx = requestPx,
                // 首帧不画占位色，避免重装后缓存为空时上滑闪白。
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

    // ---- 曲名连续过渡（v0.78 Step 1 / v0.78.1 修正）----
    // 过渡中只由本 overlay 绘制曲名；迷你条曲名 2% 内让位，播放页真实标题 90% 才在
    // overlay 背后淡入，98% 时两端位置/字号/字重已经重合，撤掉 overlay 无跳变。
    val sourceTitle = miniTitleRect
    // 从第一帧拖动就接管曲名（overlay 与迷你条标题同位置同字号，下面那份即使还在也完全重合），
    // 这样 mini contentAlpha 0%→2% 的淡出不会出现「标题先淡没、overlay 还没画」的一帧空窗。
    val sharingTitle = hasTrack && sourceTitle != null &&
        playerProgress > 0.001f && playerProgress < 0.98f
    LaunchedEffect(sharingTitle) {
        if (sharingTitle) {
            sharedTitleShown = true
            Diag.log(
                DiagTag.SURFACE,
                "shared title SHOW progress=${diagProgress(playerProgress)} " +
                    "src=${sourceTitle?.diagRect()} page=$playerPage",
            )
        } else if (sharedTitleShown) {
            Diag.log(
                DiagTag.SURFACE,
                "shared title HIDE progress=${diagProgress(playerProgress)} page=$playerPage",
            )
        }
    }
    if (sharingTitle && sourceTitle != null) {
        val layoutTarget = playerTitleMeasured
            ?.takeIf { it.rect.width > 1f && it.rect.height > 1f }
            ?.let { it.rect.translate(0f, -it.topOffset) }
        // 标题跟着「卡片顶边 + 顶部留白」走：2% 前与迷你条标题重合，2%→6% 平滑追上卡片顶边，
        // 之后始终在封面上方（v0.78.1 修 p≈0.3/0.6 标题压封面导致对比度低）。
        val miniTop = rect?.top ?: sourceTitle.top
        val sourceMargin = sourceTitle.top - miniTop
        val endMargin = layoutTarget?.top ?: sourceMargin
        val ride = smoothStep(0.02f, 0.06f, playerProgress)
        val cardRelativeTop = topPx + sourceMargin +
            (endMargin - sourceMargin) * playerProgress
        val followedTop = sourceTitle.top + (cardRelativeTop - sourceTitle.top) * ride
        // 真实标题 90% 开始在 override 背后淡入；80%→90% 把标题位置混到它当前的
        // translationY 位置，90% 时两者完全重合，98% 撤掉 overlay 无跳变。
        val translatedTop = layoutTarget?.let { it.top + topPx }
        val align = smoothStep(0.80f, 0.90f, playerProgress)
        val titleTop = if (translatedTop != null) {
            followedTop + (translatedTop - followedTop) * align
        } else {
            followedTop
        }
        // 只有目标 rect 已量到时才做字号/宽高插值；首帧仍用迷你条样式。
        val morph = if (layoutTarget != null) {
            ((playerProgress - 0.06f) / (0.90f - 0.06f)).coerceIn(0f, 1f)
        } else {
            0f
        }
        MorphingTitle(
            text = state.currentTrack?.title.orEmpty(),
            startRect = sourceTitle,
            endRect = layoutTarget ?: sourceTitle,
            progress = morph,
            top = titleTop,
            modifier = Modifier
                .fillMaxSize()
                .layer(AppLayer.Player + 1f),
        )
    }
}

private data class MeasuredRect(val rect: Rect, val topOffset: Float)

/**
 * 曲名连续形变：rect 提供 x/宽/高，[top] 由调用方按卡片顶边/真实标题位置计算；
 * 字号/行高/字重/颜色插值。
 *
 * 不使用 graphicsLayer scale（放大后文字会发虚）。两端样式必须与迷你条 titleMedium、
 * 播放页 headlineLarge 完全一致，这样 2% / 98% 交接时不会跳字重或颜色。
 */
@Composable
private fun MorphingTitle(
    text: String,
    startRect: Rect,
    endRect: Rect,
    progress: Float,
    top: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val startStyle = MaterialTheme.typography.titleMedium
    val endStyle = MaterialTheme.typography.headlineLarge
    val startColor = MaterialTheme.colorScheme.onSurface
    val endColor = MaterialTheme.colorScheme.onSurface
    val startWeight = startStyle.fontWeight ?: FontWeight.Normal
    val endWeight = endStyle.fontWeight ?: FontWeight.Normal
    val rect = lerpRect(startRect, endRect, progress)
    val fontSize = lerpTextUnit(startStyle.fontSize, endStyle.fontSize, progress)
    val lineHeight = lerpTextUnit(startStyle.lineHeight, endStyle.lineHeight, progress)
    val letterSpacing = lerpTextUnit(startStyle.letterSpacing, endStyle.letterSpacing, progress)
    val weight = FontWeight(
        (startWeight.weight + (endWeight.weight - startWeight.weight) * progress)
            .roundToInt()
            .coerceIn(1, 1000),
    )
    Box(modifier = modifier) {
        Text(
            text = text,
            color = lerpColor(startColor, endColor, progress),
            style = startStyle.copy(
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = weight,
                letterSpacing = letterSpacing,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), top.roundToInt()) }
                .size(
                    // 测量值恰好是文字的自然宽度；浮点取整后少 1px 就会被 Compose 省略成「…」，
                    // 所以给一点水平余量（左对齐，多余宽度不可见）。
                    with(density) { (rect.width + 8f).toDp() },
                    with(density) { rect.height.toDp() },
                )
                .clipToBounds(),
        )
    }
}

private fun lerpTextUnit(start: TextUnit, end: TextUnit, progress: Float): TextUnit {
    val startValue = if (start.isSpecified) start.value else 0f
    val endValue = if (end.isSpecified) end.value else 0f
    return (startValue + (endValue - startValue) * progress).sp
}

private fun lerpRect(a: Rect, b: Rect, t: Float): Rect = Rect(
    left = a.left + (b.left - a.left) * t,
    top = a.top + (b.top - a.top) * t,
    right = a.right + (b.right - a.right) * t,
    bottom = a.bottom + (b.bottom - a.bottom) * t,
)
