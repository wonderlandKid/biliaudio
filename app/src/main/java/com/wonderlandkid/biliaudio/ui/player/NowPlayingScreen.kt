package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.player.PlaybackController
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.layout.Placeable
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.layers.smoothStep
import com.wonderlandkid.biliaudio.ui.player.lyrics.NowPlayingLyricsPane
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.TimeUtils
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PlayerPage { Queue, Cover, Lyrics }

private const val HEADING_SWITCH = 0.42f
private const val SIDE_MINI_MEDIA_END = 0.16f

/** 全屏标题与封面同时可读的最小封面边长；低于它时压缩布局或降为单行标题。 */
private val ExpandedCoverMinSide = 120.dp

private const val LoadingHintDelayMs = 350L

private enum class PlayerSlot { CompactHeading, ExpandedHeadingSlot, ExpandedHeading, Pager, Controls, More }

internal data class PlayerViewport(
    val compactContentSize: DpSize,
    val expandedContentSize: DpSize,
    val statusBarInset: Dp,
    val bottomInset: Dp,
    val coverRequestPx: Int,
    val headingDrag: Modifier,
    val onOpenArtist: (String) -> Unit,
    val onOpenAlbum: (Long) -> Unit,
)

private data class PlayerSceneLayout(
    val targetSize: IntSize,
    val targetContentTop: Int,
    val targetControlsY: Int,
    val controlsY: Int,
)

@Composable
internal fun NowPlayingScreen(
    progress: Float,
    initialPage: PlayerPage,
    onPageChanged: (PlayerPage) -> Unit,
    viewport: PlayerViewport,
    modifier: Modifier = Modifier,
    controller: PlaybackController = rememberAppContainer().playbackController,
) {
    val playback = controller.state.collectAsStateWithLifecycle()
    // 进度只由迷你条和拖动区读取，避免每 250ms 重排标题、封面和队列。
    val state by remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) { playback.value.copy(positionMs = 0L) }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val expanded = progress == 1f
    val showLoading = rememberLoadingHint(state, expanded)
    LaunchedEffect(state.currentTrack == null, expanded) {
        if (expanded && state.currentTrack == null) {
            Diag.log(DiagTag.NOW_PLAYING, "empty state: no current track")
        }
    }

    LaunchedEffect(state.error, expanded) {
        val error = state.error ?: return@LaunchedEffect
        if (expanded) {
            snackbarHostState.showSnackbar(error)
            controller.dismissError()
        }
    }

    Box(modifier) {
        if (state.currentTrack == null) {
            if (progress > 0f) {
                EmptyState(
                    title = "还没有正在播放的内容",
                    description = "从专辑或音乐库选择一首歌开始播放",
                    modifier = Modifier.align(Alignment.Center),
                    icon = {
                        Icon(
                            Icons.Rounded.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                    },
                )
            }
        } else {
            if (progress < SIDE_MINI_MEDIA_END && state.trackDurationMs > 0L) {
                MiniProgress(
                    playback = playback,
                    modifier = Modifier.size(viewport.compactContentSize)
                        .graphicsLayer { alpha = 1f - smoothStep(0f, SIDE_MINI_MEDIA_END, progress) },
                )
            }
            NowPlayingBody(
                state = state,
                progress = progress,
                initialPage = initialPage,
                onPageChanged = onPageChanged,
                viewport = viewport,
                controller = controller,
            )
        }
        if (expanded) {
            if (showLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .padding(top = viewport.statusBarInset)
                        .semantics { stateDescription = "正在加载" }
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                )
            }
            BiliSnackbarHost(
                snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
                bottomInset = viewport.bottomInset,
            )
        }
    }
}

@Composable
private fun NowPlayingBody(
    state: PlaybackState,
    progress: Float,
    initialPage: PlayerPage,
    onPageChanged: (PlayerPage) -> Unit,
    viewport: PlayerViewport,
    controller: PlaybackController,
) {
    val pagerState = rememberPagerState(initialPage = initialPage.ordinal) { PlayerPage.entries.size }
    val currentPage = PlayerPage.entries[pagerState.currentPage]
    val scope = rememberCoroutineScope()
    val goToPage: (PlayerPage) -> Unit = { page ->
        scope.launch {
            pagerState.animateScrollToPage(page.ordinal, animationSpec = BiliMotion.PlayerPageSnap)
        }
    }

    val footerReveal = smoothStep(0.76f, 0.96f, progress)
    // 实时频谱订阅提到分页之外：封面页被 Pager 回收时不取消采样，回切沿用当前平滑状态。
    val levels = rememberSeekLevels(state, footerReveal > 0f)
    val useExpandedHeading = progress >= HEADING_SWITCH

    LaunchedEffect(useExpandedHeading) {
        val layout = if (useExpandedHeading) "expanded" else "compact"
        Diag.log(DiagTag.NOW_PLAYING, "heading layout=$layout progress=${diagProgress(progress)}")
    }

    LaunchedEffect(currentPage) {
        onPageChanged(currentPage)
        Diag.log(DiagTag.NOW_PLAYING, "page=${currentPage.name.lowercase()}")
    }

    NowPlayingScene(
        state = state,
        progress = progress,
        pagerState = pagerState,
        levels = levels,
        footerReveal = footerReveal,
        viewport = viewport,
        controller = controller,
        goToPage = goToPage,
    )
}

@Composable
private fun NowPlayingScene(
    state: PlaybackState,
    progress: Float,
    pagerState: PagerState,
    levels: State<FloatArray?>?,
    footerReveal: Float,
    viewport: PlayerViewport,
    controller: PlaybackController,
    goToPage: (PlayerPage) -> Unit,
) {
    val compact = progress == 0f
    val expanded = progress == 1f
    val entry = state.currentEntry
    val currentPage = PlayerPage.entries[pagerState.currentPage]
    val sideMiniMediaAlpha = 1f - smoothStep(0f, SIDE_MINI_MEDIA_END, progress)
    val rawTitle = state.currentTrack?.title.orEmpty()
    val title = remember(rawTitle) { rawTitle.trim().replace(Regex("\\s+"), " ") }
    val artist = (if (state.previewOwner != null) "试听中 · " else "") + entry?.artist.orEmpty()
    val album = entry?.albumTitle.orEmpty()
    val useExpandedHeading = progress >= HEADING_SWITCH
    val compactAlpha = 1f - smoothStep(0.06f, HEADING_SWITCH, progress)
    val expandedAlpha = smoothStep(0.48f, 0.76f, progress)

    // 全屏标题槽的估算读数需在 composition 中取，measure 阶段不能再读主题/密度。
    val density = LocalDensity.current
    val estimatedSeekAreaPx = with(density) {
        (SeekBarHeight + Spacing.xs + MaterialTheme.typography.labelSmall.lineHeight.toDp() + Spacing.sm)
            .roundToPx()
    }

    SubcomposeLayout(Modifier.fillMaxSize().clipToBounds()) { constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val targetSize = if (expanded) IntSize(width, height) else {
            IntSize(
                viewport.expandedContentSize.width.roundToPx(),
                viewport.expandedContentSize.height.roundToPx(),
            )
        }
        val heading = measureHeading(
            viewport, targetSize, if (compact) width else viewport.compactContentSize.width.roundToPx(),
            useExpandedHeading, estimatedSeekAreaPx, title, artist, album,
            albumId = entry?.albumId?.takeIf { expanded && state.previewOwner == null },
        )
        val targetContentTop = heading.contentTop
        val targetViewportHeight = targetSize.height - targetContentTop
        val targetControlsHeight = ExpandedPlayControlSize.roundToPx().coerceAtMost(targetViewportHeight)
        val targetControlsY = (targetSize.height - targetControlsHeight -
            viewport.bottomInset.roundToPx() - heading.bottomGap)
            .coerceAtLeast(targetContentTop)
        val sideMiniControls = !expanded && currentPage != PlayerPage.Cover
        val controls = subcompose(PlayerSlot.Controls) {
            SceneControls(state, controller, pagerState, progress, sideMiniControls, footerReveal, goToPage)
        }.single().measure(controlsConstraints(width, height, viewport, targetViewportHeight, progress, sideMiniControls))
        val compactControlsY = ((viewport.compactContentSize.height.roundToPx() - CompactControlSize.roundToPx()) / 2)
            .coerceAtLeast(0)
        val controlsY = lerp(compactControlsY, targetControlsY, if (sideMiniControls) 0f else progress)
            .coerceIn(0, (height - controls.height).coerceAtLeast(0))
        val sceneLayout = PlayerSceneLayout(
            targetSize = targetSize,
            targetContentTop = targetContentTop,
            targetControlsY = targetControlsY,
            controlsY = controlsY,
        )
        val pages = subcompose(PlayerSlot.Pager) {
            NowPlayingPages(
                state = state,
                progress = progress,
                pagerState = pagerState,
                levels = levels,
                viewport = viewport,
                scene = sceneLayout,
                footerReveal = footerReveal,
                sideMiniMediaAlpha = sideMiniMediaAlpha,
                controller = controller,
                goToPage = goToPage,
            )
        }.single().measure(Constraints.fixed(width, height))
        val more = if (expandedAlpha > 0f) {
            subcompose(PlayerSlot.More) {
                NowPlayingOptionsMenu(
                    enabled = expanded,
                    audioSource = state.audioSource,
                    isLocalAlbum = entry?.isLocalAlbum == true,
                    onSwitchAudioSource = controller::switchAudioSource,
                )
            }.single().measure(Constraints(maxWidth = width, maxHeight = height))
        } else null
        layout(width, height) {
            if (compactAlpha > 0f) {
                heading.placeable.placeRelativeWithLayer(heading.x, heading.y) { alpha = compactAlpha }
            }
            // 封面经过标题时由绘制顺序处理遮挡。
            pages.placeRelative(0, 0)
            // 真实按钮和封面页一起移动，触摸独立于 Pager 的惯性滚动。
            val controlsX = if (sideMiniControls) 0 else {
                (pagerState.getOffsetDistanceInPages(PlayerPage.Cover.ordinal) * width).roundToInt()
            }
            if (controlsX + controls.width > 0 && controlsX < width) {
                controls.placeRelative(controlsX, controlsY)
            }
            // 标题接收点击和下拉。拖动越过标题切换点后仍保留同一手势节点。
            if (!compact) heading.full.placeRelativeWithLayer(0, heading.fullY) {
                alpha = expandedAlpha
            }
            more?.placeRelativeWithLayer(width - more.width, heading.y) { alpha = expandedAlpha }
        }
    }
}

private fun SubcomposeMeasureScope.controlsConstraints(
    width: Int,
    height: Int,
    viewport: PlayerViewport,
    targetViewportHeight: Int,
    progress: Float,
    sideMiniControls: Boolean,
): Constraints {
    val maxWidth = if (sideMiniControls) minOf(width, viewport.compactContentSize.width.roundToPx()) else width
    val maxHeight = if (sideMiniControls) height else lerp(height, targetViewportHeight, progress)
    return Constraints(maxWidth = maxWidth, maxHeight = maxHeight)
}

@Composable
private fun SceneControls(
    state: PlaybackState,
    controller: PlaybackController,
    pagerState: PagerState,
    progress: Float,
    sideMiniControls: Boolean,
    footerReveal: Float,
    goToPage: (PlayerPage) -> Unit,
) {
    val compact = progress == 0f
    val expanded = progress == 1f
    val controlProgress = if (sideMiniControls) 0f else progress
    val sideMiniMediaAlpha = 1f - smoothStep(0f, SIDE_MINI_MEDIA_END, progress)
    ControlsRow(
        state = state,
        reflow = controlProgress,
        extrasAlpha = if (sideMiniControls) 0f else footerReveal,
        interactive = compact || expanded,
        onTogglePlay = {
            if (pagerState.isScrollInProgress) Diag.log(DiagTag.NOW_PLAYING, "play tap during pager settle")
            controller.togglePlayPause()
        },
        onNext = controller::next,
        onPrevious = controller::previous,
        onCyclePlaybackMode = controller::cyclePlaybackMode,
        onOpenPlaylist = { goToPage(PlayerPage.Queue) },
        modifier = if (sideMiniControls) {
            Modifier.graphicsLayer { alpha = sideMiniMediaAlpha }
                .then(if (compact) Modifier else Modifier.semantics { hideFromAccessibility() })
        } else Modifier,
    )
}

private data class MeasuredHeading(
    val full: Placeable,
    val fullY: Int,
    val placeable: Placeable,
    val x: Int,
    val y: Int,
    val contentTop: Int,
    val bottomGap: Int,
)

private fun SubcomposeMeasureScope.measureHeading(
    viewport: PlayerViewport,
    targetSize: IntSize,
    compactWidth: Int,
    useExpandedHeading: Boolean,
    estimatedSeekAreaPx: Int,
    title: String,
    artist: String,
    album: String,
    albumId: Long?,
): MeasuredHeading {
    val fullPadding = Spacing.lg.roundToPx()
    val fullHeadingY = (viewport.statusBarInset + Spacing.sm).roundToPx()
    val headingConstraints = Constraints(
        maxWidth = (targetSize.width - 2 * fullPadding - 48.dp.roundToPx()).coerceAtLeast(0),
        maxHeight = (targetSize.height - fullHeadingY).coerceAtLeast(0),
    )
    // 固定标题槽：用两行/一行模板测量，封面终点只跟视口与字号有关，不随曲名行数变化。
    val slotProbes = subcompose(PlayerSlot.ExpandedHeadingSlot) {
        NowPlayingHeading("M\nM", "M", "", expanded = true, maxTitleLines = 2)
        NowPlayingHeading("M", "M", "", expanded = true, maxTitleLines = 1)
    }
    val twoLineSlot = slotProbes[0].measure(headingConstraints)
    val oneLineSlot = slotProbes[1].measure(headingConstraints)
    val headingPlan = expandedHeadingPlan(
        viewportHeightPx = targetSize.height,
        headingY = fullHeadingY,
        twoLineHeightPx = twoLineSlot.height,
        controlsHeightPx = ExpandedPlayControlSize.roundToPx(),
        bottomInsetPx = viewport.bottomInset.roundToPx(),
        estimatedSeekAreaPx = estimatedSeekAreaPx,
        minCoverSidePx = ExpandedCoverMinSide.roundToPx(),
        headingGapPx = Spacing.sm.roundToPx(),
        tightHeadingGapPx = Spacing.xs.roundToPx(),
        bottomGapPx = Spacing.xxl.roundToPx(),
        tightBottomGapPx = Spacing.sm.roundToPx(),
    )
    val headingSlotHeight = if (headingPlan.titleLines == 2) twoLineSlot.height else oneLineSlot.height
    val artistLimit = (headingConstraints.maxWidth * 0.5f).toDp()
    val fullHeading = subcompose(PlayerSlot.ExpandedHeading) {
        NowPlayingHeading(
            title = title,
            artist = artist,
            album = album,
            expanded = true,
            maxTitleLines = headingPlan.titleLines,
            modifier = viewport.headingDrag.fillMaxSize().padding(horizontal = Spacing.lg),
            artistLimit = artistLimit,
            onArtist = albumId?.let { { viewport.onOpenArtist(artist) } },
            onAlbum = albumId?.let { { viewport.onOpenAlbum(it) } },
        )
    }.single().measure(Constraints.fixed(headingConstraints.maxWidth + 2 * fullPadding, headingSlotHeight))
    val compactStart = (Spacing.sm + BiliLayout.listCoverSize + Spacing.md).roundToPx()
    val compactEnd = Spacing.sm.roundToPx() + 3 * CompactControlSize.roundToPx() + Spacing.xs.roundToPx()
    val heading = if (useExpandedHeading) fullHeading else {
        subcompose(PlayerSlot.CompactHeading) {
            NowPlayingHeading(title, artist, album, expanded = false)
        }.single().measure(
            Constraints(
                maxWidth = (compactWidth - compactStart - compactEnd).coerceAtLeast(0),
                maxHeight = viewport.compactContentSize.height.roundToPx(),
            ),
        )
    }
    val headingX = if (useExpandedHeading) fullPadding else compactStart
    val headingY = if (useExpandedHeading) fullHeadingY else {
        ((viewport.compactContentSize.height.roundToPx() - heading.height) / 2).coerceAtLeast(0)
    }
    val targetContentTop = (fullHeadingY + headingSlotHeight + headingPlan.headingGapPx)
        .coerceAtMost(targetSize.height)
    return MeasuredHeading(fullHeading, fullHeadingY, heading, headingX, headingY, targetContentTop, headingPlan.bottomGapPx)
}

@Composable
private fun NowPlayingPages(
    state: PlaybackState,
    progress: Float,
    pagerState: PagerState,
    levels: State<FloatArray?>?,
    viewport: PlayerViewport,
    scene: PlayerSceneLayout,
    footerReveal: Float,
    sideMiniMediaAlpha: Float,
    controller: PlaybackController,
    goToPage: (PlayerPage) -> Unit,
) {
    val compact = progress == 0f
    val expanded = progress == 1f
    val sideReveal = smoothStep(0.54f, 0.95f, progress)
    val sideTop = with(LocalDensity.current) { scene.targetContentTop.toDp() } * progress
    val showSideContent = progress >= 0.45f
    // 放在分页外，歌词页回收左页时仍保留各队列的位置。
    val positions = remember { mutableMapOf<String, LazyListState>() }
    HorizontalPager(
        state = pagerState,
        flingBehavior = PagerDefaults.flingBehavior(
            state = pagerState,
            snapAnimationSpec = BiliMotion.PlayerPageSnap,
        ),
        userScrollEnabled = expanded,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        val pageType = PlayerPage.entries[page]
        val sidePage = pageType != PlayerPage.Cover
        Box(Modifier.fillMaxSize()) {
            if (!sidePage || !expanded) {
                // 两侧页转场只在紧凑位置渐显封面和控件。提前组合可预热封面。
                val mediaModifier = if (sidePage) {
                    Modifier
                        .size(viewport.compactContentSize)
                        .graphicsLayer { alpha = sideMiniMediaAlpha }
                        .then(if (compact) Modifier else Modifier.semantics { hideFromAccessibility() })
                } else {
                    Modifier.fillMaxSize()
                }
                NowPlayingMedia(
                    state = state,
                    progress = if (sidePage) 0f else progress,
                    footerReveal = if (sidePage) 0f else footerReveal,
                    levels = levels,
                    scene = scene,
                    viewport = viewport,
                    controller = controller,
                    onOpenLyrics = { goToPage(PlayerPage.Lyrics) },
                    modifier = mediaModifier,
                )
            }
            if (sidePage) {
                val sideModifier = Modifier
                    .fillMaxSize()
                    .padding(top = sideTop, bottom = viewport.bottomInset * progress)
                    .graphicsLayer { alpha = sideReveal }
                    .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() })
                if (pageType == PlayerPage.Queue) {
                    if (showSideContent) {
                        QueuePage(controller, state, positions, sideModifier)
                    }
                } else if (showSideContent) {
                    NowPlayingLyricsPane(modifier = sideModifier)
                }
            }
        }
    }
}

@Composable
private fun NowPlayingHeading(
    title: String,
    artist: String,
    album: String,
    expanded: Boolean,
    maxTitleLines: Int = 2,
    modifier: Modifier = Modifier,
    artistLimit: Dp = Dp.Infinity,
    onArtist: (() -> Unit)? = null,
    onAlbum: (() -> Unit)? = null,
) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Text(
            text = title,
            style = if (expanded) typography.headlineLarge.copy(lineBreak = LineBreak.Heading)
                else typography.titleMedium,
            autoSize = if (expanded) remember(typography) {
                TextAutoSize.StepBased(
                    minFontSize = typography.titleLarge.fontSize,
                    maxFontSize = typography.headlineLarge.fontSize,
                    stepSize = 2.sp,
                )
            } else null,
            color = colors.onSurface,
            maxLines = if (expanded) maxTitleLines else 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (expanded) Spacer(Modifier.height(Spacing.xxs))
        if (expanded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val both = artist.isNotBlank() && album.isNotBlank()
                if (artist.isNotBlank()) HeadingLink(artist, onArtist, if (both) artistLimit else Dp.Infinity)
                if (both) Text(" · ", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                if (album.isNotBlank()) HeadingLink(album, onAlbum)
            }
        } else if (artist.isNotBlank()) {
            Text(artist, style = typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HeadingLink(text: String, action: (() -> Unit)?, limit: Dp = Dp.Infinity) {
    Text(
        text = text,
        modifier = Modifier.widthIn(max = limit).then(if (action == null) Modifier else Modifier.clickable(onClick = action)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun NowPlayingMedia(
    state: PlaybackState,
    progress: Float,
    footerReveal: Float,
    levels: State<FloatArray?>?,
    scene: PlayerSceneLayout,
    viewport: PlayerViewport,
    controller: PlaybackController,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expanded = progress == 1f
    Layout(
        modifier = modifier,
        content = {
            CoverImage(
                url = remember(state.currentEntry) { state.currentEntry?.coverModel() },
                requestSizePx = viewport.coverRequestPx,
                cornerRadius = lerp(BiliLayout.listCoverCorner, Dimens.heroCorner, progress),
                modifier = if (expanded) Modifier.clickable {
                    onOpenLyrics()
                } else Modifier,
            )
            Box(
                Modifier
                    .graphicsLayer { alpha = footerReveal }
                    .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() }),
            ) {
                if (progress > 0f) {
                    NowPlayingSeekArea(
                        controller = controller,
                        levels = levels,
                        enabled = expanded,
                    )
                }
            }
        },
    ) { (art, seek), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val compactPadding = Spacing.sm.roundToPx()
        val pagePadding = Spacing.lg.roundToPx()
        val miniHeight = viewport.compactContentSize.height
        val targetViewportHeight = scene.targetSize.height - scene.targetContentTop
        val targetSeekWidth = (scene.targetSize.width - 2 * pagePadding).coerceAtLeast(0)
        val slider = seek.measure(Constraints.fixedWidth(targetSeekWidth).copy(maxHeight = targetViewportHeight))
        val miniCenter = miniHeight.roundToPx() / 2
        val compactCoverSize = BiliLayout.listCoverSize.roundToPx().coerceAtMost(miniHeight.roundToPx())
        val compactCoverTop = miniCenter - compactCoverSize / 2
        val coverBounds = playerCoverBounds(
            compact = IntRect(
                left = compactPadding,
                top = compactCoverTop,
                right = compactPadding + compactCoverSize,
                bottom = compactCoverTop + compactCoverSize,
            ),
            expandedArea = IntRect(
                left = pagePadding,
                top = scene.targetContentTop,
                right = pagePadding + targetSeekWidth,
                bottom = (scene.targetControlsY - slider.height).coerceAtLeast(scene.targetContentTop),
            ),
            verticalPadding = compactPadding,
            progress = progress,
        )
        val coverSize = coverBounds.width.coerceAtMost(minOf(width, height))
        val cover = art.measure(Constraints.fixed(coverSize, coverSize))
        layout(width, height) {
            cover.placeRelative(coverBounds.left, coverBounds.top)
            if (footerReveal > 0f) {
                slider.placeRelative((width - slider.width) / 2, scene.controlsY - slider.height)
            }
        }
    }
}

@Composable
private fun NowPlayingSeekArea(
    controller: PlaybackController,
    levels: State<FloatArray?>?,
    enabled: Boolean,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val uid = state.currentTrack?.uid
    val duration = state.trackDurationMs
    val preview = remember(uid, duration) { mutableStateOf<Long?>(null) }
    val pending = remember(uid, duration) { mutableStateOf<Long?>(null) }
    val seekSequence = remember(uid, duration) { mutableStateOf(0L) }
    val target = pending.value
    val confirmed = target != null && (state.positionMs == target ||
        (state.positionDiscontinuitySeq != seekSequence.value && seekAcknowledged(target, state.positionMs)))
    LaunchedEffect(target, confirmed, state.error, uid, duration) {
        if (target == null) return@LaunchedEffect
        if (!confirmed && state.error == null) {
            delay(1500)
            Diag.log(DiagTag.NOW_PLAYING, "seek preview timeout")
        }
        pending.value = null
    }
    // 松手先交给待确认位置，直到播放状态追上，时间标签和光标始终使用同一个值。
    val displayed = preview.value ?: target ?: state.positionMs
    Column {
        PlaybackSeekBar(
            isPlaying = state.isPlaying,
            levels = levels,
            trackUid = state.currentTrack?.uid,
            onPreview = {
                if (it != null) pending.value = null
                preview.value = it
            },
            positionMs = displayed,
            durationMs = state.trackDurationMs,
            onSeek = { position ->
                seekSequence.value = state.positionDiscontinuitySeq
                pending.value = position
                controller.seekToTrackPosition(position)
            },
            enabled = enabled,
        )
        Spacer(Modifier.height(Spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
            val timeColor = MaterialTheme.colorScheme.onSurfaceVariant
            Text(TimeUtils.formatDuration(displayed), style = timeStyle, color = timeColor)
            Crossfade(
                targetState = state.audioLabel,
                modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
                animationSpec = tween(BiliMotion.AudioLabelFadeMs, easing = BiliMotion.Emphasized),
                label = "AudioLabel",
            ) { label ->
                if (label == null) return@Crossfade
                val text = remember(label) {
                    buildAnnotatedString {
                        label.codec?.let { withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(it) } }
                        label.kbps?.let {
                            if (length > 0) append(" · ")
                            append("$it kbps")
                        }
                    }
                }
                Text(text, Modifier.fillMaxWidth(),
                    style = timeStyle, fontWeight = FontWeight.Normal,
                    color = timeColor.copy(alpha = 0.82f), textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(TimeUtils.formatDuration(state.trackDurationMs), style = timeStyle, color = timeColor)
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}

@Composable
private fun rememberLoadingHint(state: PlaybackState, expanded: Boolean): Boolean {
    val waiting = expanded && state.isLoading && !state.isPlaying && state.error == null
    var showLoading by remember(waiting, state.currentTrack?.uid) { mutableStateOf(false) }
    LaunchedEffect(waiting, state.currentTrack?.uid) {
        if (waiting) {
            delay(LoadingHintDelayMs)
            showLoading = true
            Diag.log(DiagTag.NOW_PLAYING, "loading hint visible index=${state.currentIndex}")
        }
    }
    return showLoading
}

@Composable
internal fun MiniProgressLine(fraction: Float, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.padding(horizontal = Dimens.cardCorner).padding(bottom = Spacing.xs)
                .fillMaxWidth().height(2.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}
