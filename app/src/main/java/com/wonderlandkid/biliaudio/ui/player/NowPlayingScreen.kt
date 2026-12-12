package com.wonderlandkid.biliaudio.ui.player

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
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
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.TrackTrim
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.layers.smoothStep
import com.wonderlandkid.biliaudio.ui.player.lyrics.NowPlayingLyricsPane
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.TimeUtils
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COVER_PAGE = 0
private const val LYRICS_PAGE = 1

private const val HEADING_SWITCH = 0.42f
private const val LYRICS_MINI_MEDIA_END = 0.16f

/** 全屏标题与封面同时可读的最小封面边长；低于它时压缩布局或降为单行标题。 */
private val ExpandedCoverMinSide = 120.dp

private const val LoadingHintDelayMs = 350L

private enum class PlayerSlot { CompactHeading, ExpandedHeadingSlot, ExpandedHeading, Pager, Controls, More }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    progress: Float,
    initialPage: Int,
    onPageChanged: (Int) -> Unit,
    compactContentSize: DpSize,
    expandedContentSize: DpSize,
    statusBarInset: Dp,
    bottomInset: Dp,
    coverRequestPx: Int,
    modifier: Modifier = Modifier,
    viewModel: NowPlayingViewModel = appViewModel { container ->
        NowPlayingViewModel(container.playbackController)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val expanded = progress == 1f
    val showLoading = rememberLoadingHint(state, expanded)
    var showPlaylist by rememberSaveable { mutableStateOf(false) }
    var playlistPanelOpened by remember { mutableStateOf(false) }
    LaunchedEffect(showPlaylist) {
        if (showPlaylist) {
            playlistPanelOpened = true
            Diag.log(
                DiagTag.NOW_PLAYING,
                "playlist panel OPEN queue=${state.queue.size} index=${state.currentIndex}",
            )
        } else if (playlistPanelOpened) {
            Diag.log(DiagTag.NOW_PLAYING, "playlist panel CLOSE")
        }
    }

    LaunchedEffect(state.currentTrack == null, expanded) {
        if (expanded && state.currentTrack == null) {
            Diag.log(DiagTag.NOW_PLAYING, "empty state: no current track")
        }
    }

    LaunchedEffect(state.error, expanded) {
        val error = state.error ?: return@LaunchedEffect
        if (expanded) {
            snackbarHostState.showSnackbar(error)
            viewModel.dismissError()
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
            NowPlayingBody(
                state = state,
                progress = progress,
                initialPage = initialPage,
                onPageChanged = onPageChanged,
                compactContentSize = compactContentSize,
                expandedContentSize = expandedContentSize,
                statusBarInset = statusBarInset,
                bottomInset = bottomInset,
                coverRequestPx = coverRequestPx,
                onTrim = viewModel::setTrackTrim,
                onSeek = viewModel::seekToTrackPosition,
                onTogglePlay = viewModel::togglePlayPause,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onCyclePlaybackMode = viewModel::cyclePlaybackMode,
                onOpenPlaylist = { showPlaylist = true },
                onSwitchAudioSource = viewModel::switchAudioSource,
            )
        }
        if (expanded) {
            if (showLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .padding(top = statusBarInset)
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
                bottomInset = bottomInset,
            )
        }
    }

    if (showPlaylist) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showPlaylist = false },
            sheetState = sheetState,
            dragHandle = null,
        ) {
            PlaylistPanel(
                state = state,
                onSelectIndex = { index ->
                    viewModel.jumpToQueueIndex(index)
                    showPlaylist = false
                },
            )
        }
    }
}

@Composable
private fun NowPlayingBody(
    state: PlaybackState,
    progress: Float,
    initialPage: Int,
    onPageChanged: (Int) -> Unit,
    compactContentSize: DpSize,
    expandedContentSize: DpSize,
    statusBarInset: Dp,
    bottomInset: Dp,
    coverRequestPx: Int,
    onTrim: (String, Int) -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onSwitchAudioSource: (PlaybackAudioSource) -> Unit,
) {
    val trimUid = state.currentTrack?.let { it.uid.ifBlank { "album:${it.albumId}" } }
    val context = LocalContext.current
    val trimPreferences = remember(context) { TrackTrim.preferences(context) }
    var trimLevel by remember(trimUid, trimPreferences) {
        mutableIntStateOf(trimUid?.let { trimPreferences.getInt(it, 0) }
            ?.coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel) ?: 0)
    }
    DisposableEffect(trimUid, trimPreferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
            if (trimUid != null && (key == trimUid || key == null)) {
                trimLevel = preferences.getInt(trimUid, 0).coerceIn(-TrackTrim.MaxLevel, TrackTrim.MaxLevel)
            }
        }
        trimPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { trimPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val changeTrim: (Int) -> Unit = { level ->
        if (trimUid != null && level != trimLevel) {
            trimLevel = level
            onTrim(trimUid, level)
        }
    }
    val entry = state.queue.getOrNull(state.currentIndex)
    val compact = progress == 0f
    val expanded = progress == 1f
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(COVER_PAGE, LYRICS_PAGE)) { 2 }
    val scope = rememberCoroutineScope()
    val footerReveal = smoothStep(0.76f, 0.96f, progress)
    val lyricReveal = smoothStep(0.54f, 0.95f, progress)
    val lyricMiniMediaAlpha = 1f - smoothStep(0f, LYRICS_MINI_MEDIA_END, progress)
    val lyricMiniMediaVisible = lyricMiniMediaAlpha > 0f
    val rawTitle = state.currentTrack?.title.orEmpty()
    val title = remember(rawTitle) { rawTitle.trim().replace(Regex("\\s+"), " ") }
    val artist = entry?.artist.orEmpty()
    val album = entry?.albumTitle.orEmpty()
    val useExpandedHeading = progress >= HEADING_SWITCH
    val headingOpacity = if (useExpandedHeading) {
        smoothStep(0.48f, 0.76f, progress)
    } else {
        1f - smoothStep(0.06f, HEADING_SWITCH, progress)
    }

    LaunchedEffect(useExpandedHeading) {
        val layout = if (useExpandedHeading) "expanded" else "compact"
        Diag.log(DiagTag.NOW_PLAYING, "heading layout=$layout progress=${diagProgress(progress)}")
    }

    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
        Diag.log(DiagTag.NOW_PLAYING, "page=${if (pagerState.currentPage == LYRICS_PAGE) "lyrics" else "cover"}")
    }

    LaunchedEffect(pagerState.currentPage, lyricMiniMediaVisible) {
        if (pagerState.currentPage == LYRICS_PAGE) {
            Diag.log(
                DiagTag.NOW_PLAYING,
                "lyrics mini media visible=$lyricMiniMediaVisible progress=${diagProgress(progress)}",
            )
        }
    }

    BackHandler(enabled = expanded && pagerState.currentPage == LYRICS_PAGE) {
        Diag.log(DiagTag.NOW_PLAYING, "back lyrics → cover")
        scope.launch { pagerState.animateScrollToPage(COVER_PAGE) }
    }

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
            IntSize(expandedContentSize.width.roundToPx(), expandedContentSize.height.roundToPx())
        }
        val fullPadding = Spacing.lg.roundToPx()
        val fullHeadingY = (statusBarInset + Spacing.sm).roundToPx()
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
            oneLineHeightPx = oneLineSlot.height,
            controlsHeightPx = ExpandedPlayControlSize.roundToPx(),
            bottomInsetPx = bottomInset.roundToPx(),
            estimatedSeekAreaPx = estimatedSeekAreaPx,
            minCoverSidePx = ExpandedCoverMinSide.roundToPx(),
            headingGapPx = Spacing.sm.roundToPx(),
            tightHeadingGapPx = Spacing.xs.roundToPx(),
            bottomGapPx = Spacing.xxl.roundToPx(),
            tightBottomGapPx = Spacing.sm.roundToPx(),
        )
        val headingSlotHeight = if (headingPlan.titleLines == 2) twoLineSlot.height else oneLineSlot.height
        val fullHeading = subcompose(PlayerSlot.ExpandedHeading) {
            NowPlayingHeading(
                title = title,
                artist = artist,
                album = album,
                expanded = true,
                maxTitleLines = headingPlan.titleLines,
            )
        }.single().measure(headingConstraints)
        val compactStart = (Spacing.sm + BiliLayout.listCoverSize + Spacing.md).roundToPx()
        val compactEnd = Spacing.sm.roundToPx() + 3 * CompactControlSize.roundToPx() + Spacing.md.roundToPx()
        val heading = if (useExpandedHeading) fullHeading else {
            val compactWidth = if (progress == 0f) width else compactContentSize.width.roundToPx()
            subcompose(PlayerSlot.CompactHeading) {
                NowPlayingHeading(title, artist, album, expanded = false)
            }.single().measure(
                Constraints(
                    maxWidth = (compactWidth - compactStart - compactEnd).coerceAtLeast(0),
                    maxHeight = compactContentSize.height.roundToPx(),
                ),
            )
        }
        val headingX = if (useExpandedHeading) fullPadding else compactStart
        val headingY = if (useExpandedHeading) fullHeadingY else {
            ((compactContentSize.height.roundToPx() - heading.height) / 2).coerceAtLeast(0)
        }
        val targetContentTop = (fullHeadingY + headingSlotHeight + headingPlan.headingGapPx)
            .coerceAtMost(targetSize.height)
        val targetViewportHeight = targetSize.height - targetContentTop
        val targetControlsHeight = ExpandedPlayControlSize.roundToPx().coerceAtMost(targetViewportHeight)
        val targetControlsY = (targetSize.height - targetControlsHeight -
            bottomInset.roundToPx() - headingPlan.bottomGapPx)
            .coerceAtLeast(targetContentTop)
        val lyricMiniControls = !expanded && pagerState.currentPage == LYRICS_PAGE
        val controlProgress = if (lyricMiniControls) 0f else progress
        val controlWidth = if (lyricMiniControls) minOf(width, compactContentSize.width.roundToPx()) else width
        val controls = subcompose(PlayerSlot.Controls) {
            ControlsRow(
                state = state,
                reflow = controlProgress,
                extrasAlpha = if (lyricMiniControls) 0f else footerReveal,
                interactive = compact || expanded,
                onTogglePlay = {
                    if (pagerState.isScrollInProgress) Diag.log(DiagTag.NOW_PLAYING, "play tap during pager settle")
                    onTogglePlay()
                },
                onNext = onNext,
                onPrevious = onPrevious,
                onCyclePlaybackMode = onCyclePlaybackMode,
                onOpenPlaylist = onOpenPlaylist,
                modifier = if (lyricMiniControls) {
                    Modifier.graphicsLayer { alpha = lyricMiniMediaAlpha }
                        .then(if (compact) Modifier else Modifier.semantics { hideFromAccessibility() })
                } else Modifier,
            )
        }.single().measure(
            Constraints(maxWidth = controlWidth, maxHeight = lerp(height, targetViewportHeight, controlProgress)),
        )
        val compactControlsY = ((compactContentSize.height.roundToPx() - CompactControlSize.roundToPx()) / 2)
            .coerceAtLeast(0)
        val controlsY = lerp(compactControlsY, targetControlsY, controlProgress)
            .coerceIn(0, (height - controls.height).coerceAtLeast(0))
        val lyricTop = targetContentTop.toDp() * progress
        val pages = subcompose(PlayerSlot.Pager) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = expanded,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                Box(Modifier.fillMaxSize()) {
                    val lyricsPage = page == LYRICS_PAGE
                    if (!lyricsPage || !expanded) {
                        // 歌词转场只在紧凑位置渐显封面和控件。提前组合可预热封面。
                        val mediaModifier = if (lyricsPage) {
                            Modifier
                                .size(compactContentSize)
                                .graphicsLayer { alpha = lyricMiniMediaAlpha }
                                .then(if (compact) Modifier else Modifier.semantics { hideFromAccessibility() })
                        } else {
                            Modifier.fillMaxSize()
                        }
                        NowPlayingMedia(
                            state = state,
                            progress = if (lyricsPage) 0f else progress,
                            trimAvailable = expanded && !lyricsPage && pagerState.currentPage == COVER_PAGE,
                            footerReveal = if (lyricsPage) 0f else footerReveal,
                            miniHeight = compactContentSize.height,
                            targetSize = targetSize,
                            targetContentTop = targetContentTop,
                            targetControlsY = targetControlsY,
                            controlsY = controlsY,
                            coverRequestPx = coverRequestPx,
                            trimUid = trimUid,
                            trimLevel = trimLevel,
                            onTrim = changeTrim,
                            onSeek = onSeek,
                            onOpenLyrics = { scope.launch { pagerState.animateScrollToPage(LYRICS_PAGE) } },
                            modifier = mediaModifier,
                        )
                    }
                    if (lyricsPage && progress >= 0.45f) {
                        NowPlayingLyricsPane(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = lyricTop, bottom = bottomInset * progress)
                                .graphicsLayer { alpha = lyricReveal }
                                .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() }),
                        )
                    }
                }
            }
        }.single().measure(Constraints.fixed(width, height))
        val more = if (useExpandedHeading && headingOpacity > 0f) {
            subcompose(PlayerSlot.More) {
                NowPlayingOptionsMenu(
                    enabled = expanded,
                    trackUid = trimUid,
                    trimLevel = trimLevel,
                    audioSource = state.audioSource,
                    isLocalAlbum = state.queue.getOrNull(state.currentIndex)?.isLocalAlbum == true,
                    onTrim = changeTrim,
                    onSwitchAudioSource = onSwitchAudioSource,
                )
            }.single().measure(Constraints(maxWidth = width, maxHeight = height))
        } else null
        layout(width, height) {
            if (headingOpacity > 0f) {
                heading.placeRelativeWithLayer(headingX, headingY) { alpha = headingOpacity }
            }
            // 封面经过标题时由绘制顺序处理遮挡。
            pages.placeRelative(0, 0)
            // 真实按钮和封面页一起移动，触摸独立于 Pager 的惯性滚动。
            val controlsX = if (lyricMiniControls) 0 else {
                (pagerState.getOffsetDistanceInPages(COVER_PAGE) * width).roundToInt()
            }
            if (controlsX + controls.width > 0 && controlsX < width) {
                controls.placeRelative(controlsX, controlsY)
            }
            more?.placeRelativeWithLayer(width - more.width, headingY) { alpha = headingOpacity }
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
) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val subtitle = if (expanded) {
        listOf(artist, album).filter { it.isNotBlank() }.joinToString(" · ")
    } else {
        artist
    }

    Column {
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
        Text(
            text = subtitle,
            style = if (expanded) typography.bodyMedium else typography.bodySmall,
            color = if (expanded) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.66f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NowPlayingMedia(
    state: PlaybackState,
    progress: Float,
    trimAvailable: Boolean,
    footerReveal: Float,
    miniHeight: Dp,
    targetSize: IntSize,
    targetContentTop: Int,
    targetControlsY: Int,
    controlsY: Int,
    coverRequestPx: Int,
    trimUid: String?,
    trimLevel: Int,
    onTrim: (Int) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expanded = progress == 1f
    var trimOpen by remember(trimUid, trimAvailable) { mutableStateOf(false) }
    var trimTouching by remember(trimUid, trimAvailable) { mutableStateOf(false) }
    LaunchedEffect(trimOpen, trimTouching, trimLevel) {
        if (trimOpen && !trimTouching) {
            delay(TrackTrimIdleMs)
            trimOpen = false
            Diag.log(DiagTag.NOW_PLAYING, "track trim timeout source=cover")
        }
    }
    BackHandler(enabled = trimAvailable && trimOpen) { trimOpen = false }

    Layout(
        modifier = modifier,
        content = {
            CoverImage(
                url = state.queue.getOrNull(state.currentIndex)?.coverModel(),
                requestSizePx = coverRequestPx,
                cornerRadius = lerp(Spacing.lg, Dimens.heroCorner, progress),
                modifier = if (expanded) Modifier.clickable {
                    if (trimOpen) trimOpen = false else onOpenLyrics()
                } else Modifier,
            )
            Box(
                Modifier
                    .graphicsLayer { alpha = footerReveal }
                    .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() }),
            ) {
                if (progress > 0f) {
                    NowPlayingSeekArea(
                        state = state,
                        coverVisible = footerReveal > 0f,
                        enabled = expanded,
                        onSeek = onSeek,
                    )
                }
            }
            Box {
                if (trimAvailable && trimUid != null) {
                    if (trimOpen) {
                        TrackTrimSlider(trimLevel, onTrim, onTouchChanged = { trimTouching = it })
                    } else {
                        Box(
                            Modifier.size(TrackTrimTouchWidth)
                                .clickable(onClickLabel = "微调本曲音量") {
                                    trimOpen = true
                                    Diag.log(DiagTag.NOW_PLAYING, "track trim visible=true source=cover")
                                }
                                .semantics {
                                    contentDescription = "本曲音量微调"
                                    stateDescription = TrackTrim.gainLabel(trimLevel)
                                },
                        )
                    }
                }
            }
        },
    ) { (art, seek, trim), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val compactPadding = Spacing.sm.roundToPx()
        val pagePadding = Spacing.lg.roundToPx()
        val targetViewportHeight = targetSize.height - targetContentTop
        val targetSeekWidth = (targetSize.width - 2 * pagePadding).coerceAtLeast(0)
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
                top = targetContentTop,
                right = pagePadding + targetSeekWidth,
                bottom = (targetControlsY - slider.height).coerceAtLeast(targetContentTop),
            ),
            verticalPadding = compactPadding,
            progress = progress,
            extraSideGap = (TrackTrimTouchWidth.roundToPx() - pagePadding).coerceAtLeast(0),
        )
        val coverSize = coverBounds.width.coerceAtMost(minOf(width, height))
        val cover = art.measure(Constraints.fixed(coverSize, coverSize))

        val trimHeight = maxOf(coverSize, TrackTrimTouchWidth.roundToPx()).coerceAtMost(height)
        val trimButton = trim.measure(Constraints(maxWidth = width, maxHeight = trimHeight))
        val trimCenter = coverBounds.right + (width - coverBounds.right) / 2
        val trimTop = (coverBounds.top + (coverSize - trimButton.height) / 2)
            .coerceIn(0, height - trimButton.height)
        layout(width, height) {
            cover.placeRelative(coverBounds.left, coverBounds.top)
            trimButton.placeRelative(
                (trimCenter - trimButton.width / 2).coerceIn(0, width - trimButton.width),
                trimTop,
            )
            if (footerReveal > 0f) slider.placeRelative((width - slider.width) / 2, controlsY - slider.height)
        }
    }
}

@Composable
private fun NowPlayingSeekArea(
    state: PlaybackState,
    coverVisible: Boolean,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
) {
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
            levels = rememberSeekLevels(state, coverVisible),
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
                onSeek(position)
            },
            enabled = enabled,
        )
        Spacer(Modifier.height(Spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = TimeUtils.formatDuration(displayed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = TimeUtils.formatDuration(state.trackDurationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
