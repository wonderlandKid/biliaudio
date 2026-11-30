package com.wonderlandkid.biliaudio.ui.player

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.layers.smoothStep
import com.wonderlandkid.biliaudio.ui.player.lyrics.NowPlayingLyricsPane
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.TimeUtils
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val COVER_PAGE = 0
private const val LYRICS_PAGE = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingScreen(
    progress: Float,
    initialPage: Int,
    onPageChanged: (Int) -> Unit,
    miniHeight: Dp,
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
                miniHeight = miniHeight,
                statusBarInset = statusBarInset,
                bottomInset = bottomInset,
                coverRequestPx = coverRequestPx,
                onSeek = viewModel::seekToTrackPosition,
                onTogglePlay = viewModel::togglePlayPause,
                onNext = viewModel::next,
                onPrevious = viewModel::previous,
                onCyclePlaybackMode = viewModel::cyclePlaybackMode,
                onOpenPlaylist = { showPlaylist = true },
            )
        }
        if (expanded) {
            if (state.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .padding(top = statusBarInset)
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent,
                )
            }
            SnackbarHost(
                snackbarHostState,
                Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset),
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
    miniHeight: Dp,
    statusBarInset: Dp,
    bottomInset: Dp,
    coverRequestPx: Int,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenPlaylist: () -> Unit,
) {
    val entry = state.queue.getOrNull(state.currentIndex)
    val expanded = progress == 1f
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(COVER_PAGE, LYRICS_PAGE)) { 2 }
    val scope = rememberCoroutineScope()
    val stacked = smoothStep(0f, 0.24f, progress)
    val reflow = smoothStep(0.24f, 0.94f, progress)
    val footerReveal = smoothStep(0.76f, 0.96f, progress)
    val lyricReveal = smoothStep(0.54f, 0.95f, progress)

    LaunchedEffect(pagerState.currentPage) {
        onPageChanged(pagerState.currentPage)
        Diag.log(DiagTag.NOW_PLAYING, "page=${if (pagerState.currentPage == LYRICS_PAGE) "lyrics" else "cover"}")
    }

    BackHandler(enabled = expanded && pagerState.currentPage == LYRICS_PAGE) {
        Diag.log(DiagTag.NOW_PLAYING, "back lyrics → cover")
        scope.launch { pagerState.animateScrollToPage(COVER_PAGE) }
    }

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            NowPlayingHeading(
                title = state.currentTrack?.title.orEmpty(),
                artist = entry?.artist.orEmpty(),
                album = entry?.albumTitle.orEmpty(),
                reflow = reflow,
            )
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = expanded,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                Box(Modifier.fillMaxSize()) {
                    val lyricsPage = page == LYRICS_PAGE
                    if (!lyricsPage || !expanded) {
                        NowPlayingCoverPage(
                            state = state,
                            progress = progress,
                            reflow = reflow,
                            footerReveal = if (lyricsPage) 0f else footerReveal,
                            miniHeight = miniHeight,
                            bottomInset = bottomInset,
                            coverRequestPx = coverRequestPx,
                            onSeek = onSeek,
                            onTogglePlay = onTogglePlay,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onCyclePlaybackMode = onCyclePlaybackMode,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenLyrics = { scope.launch { pagerState.animateScrollToPage(LYRICS_PAGE) } },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = if (lyricsPage) 1f - lyricReveal else 1f },
                        )
                    }
                    if (lyricsPage && progress >= 0.45f) {
                        NowPlayingLyricsPane(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = bottomInset * reflow)
                                .graphicsLayer { alpha = lyricReveal }
                                .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() }),
                        )
                    }
                }
            }
        },
    ) { (heading, pager), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val compactStart = (Spacing.sm + BiliLayout.listCoverSize + Spacing.md).roundToPx()
        val compactEnd = Spacing.sm.roundToPx() + 3 * CompactControlSize.roundToPx() + Spacing.md.roundToPx()
        val fullPadding = Spacing.lg.roundToPx()
        val headingX = lerp(compactStart, fullPadding, reflow)
        val headingEnd = lerp(compactEnd, fullPadding, reflow)
        val topPadding = ((statusBarInset + Spacing.sm).roundToPx() * stacked).roundToInt()
        val title = heading.measure(
            Constraints(
                maxWidth = (width - headingX - headingEnd).coerceAtLeast(0),
                maxHeight = (height - topPadding).coerceAtLeast(0),
            ),
        )
        val restingY = ((miniHeight.roundToPx() - title.height) / 2).coerceAtLeast(0)
        val headingY = lerp(restingY, (statusBarInset + Spacing.sm).roundToPx(), stacked)
        // 先在纵向腾出标题区，再展开横向排布，避免标题越过封面或控制键。
        val pagerY = ((headingY + title.height + Spacing.sm.roundToPx()) * stacked)
            .roundToInt().coerceAtMost(height)
        val pages = pager.measure(Constraints.fixed(width, height - pagerY))
        layout(width, height) {
            pages.placeRelative(0, pagerY)
            title.placeRelative(headingX, headingY)
        }
    }
}

@Composable
private fun NowPlayingHeading(
    title: String,
    artist: String,
    album: String,
    reflow: Float,
) {
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val titleStyle = lerp(typography.titleMedium, typography.headlineLarge, reflow)
    val subtitleColor = lerp(colors.onSurface.copy(alpha = 0.66f), colors.onSurfaceVariant, reflow)
    val albumAlpha = smoothStep(0.42f, 0.84f, reflow)
    val titleHeight = with(LocalDensity.current) {
        titleStyle.lineHeight.toDp() * (1f + reflow) + 1.dp
    }

    Column {
        Text(
            text = title,
            modifier = Modifier.heightIn(max = titleHeight),
            style = titleStyle,
            color = colors.onSurface,
            maxLines = if (reflow == 0f) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.xxs * reflow))
        Text(
            text = buildAnnotatedString {
                append(artist)
                if (albumAlpha > 0f && album.isNotBlank()) {
                    withStyle(SpanStyle(color = subtitleColor.copy(alpha = subtitleColor.alpha * albumAlpha))) {
                        if (artist.isNotBlank()) append(" · ")
                        append(album)
                    }
                }
            },
            style = lerp(typography.bodySmall, typography.bodyMedium, reflow),
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NowPlayingCoverPage(
    state: PlaybackState,
    progress: Float,
    reflow: Float,
    footerReveal: Float,
    miniHeight: Dp,
    bottomInset: Dp,
    coverRequestPx: Int,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expanded = progress == 1f
    val transportTravel = smoothStep(0f, 0.22f, progress)
    val seekSpace = smoothStep(0.33f, 0.68f, progress)
    Layout(
        modifier = modifier,
        content = {
            CoverImage(
                url = state.queue.getOrNull(state.currentIndex)?.coverModel(),
                requestSizePx = coverRequestPx,
                cornerRadius = lerp(Spacing.lg, Dimens.heroCorner, reflow),
                modifier = if (expanded) Modifier.clickable(onClick = onOpenLyrics) else Modifier,
            )
            Box(
                Modifier
                    .graphicsLayer { alpha = footerReveal }
                    .then(if (expanded) Modifier else Modifier.semantics { hideFromAccessibility() }),
            ) {
                if (seekSpace > 0f) {
                    NowPlayingSeekArea(state, expanded, onSeek)
                }
            }
            ControlsRow(
                state = state,
                reflow = reflow,
                extrasAlpha = footerReveal,
                interactive = progress == 0f || expanded,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onCyclePlaybackMode = onCyclePlaybackMode,
                onOpenPlaylist = onOpenPlaylist,
            )
        },
    ) { (art, seek, transport), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val compactPadding = Spacing.sm.roundToPx()
        val pagePadding = Spacing.lg.roundToPx()
        val controls = transport.measure(Constraints(maxWidth = width, maxHeight = height))
        val seekWidth = (width - 2 * pagePadding).coerceAtLeast(0)
        val slider = seek.measure(Constraints.fixedWidth(seekWidth).copy(maxHeight = height))

        val maxControlsY = (height - controls.height).coerceAtLeast(0)
        val miniCenter = miniHeight.roundToPx() / 2
        val compactControlsY = (miniCenter - controls.height / 2).coerceAtMost(maxControlsY)
        val fullControlsY = (maxControlsY - (bottomInset + Spacing.xxl).roundToPx()).coerceAtLeast(0)
        val controlsY = lerp(compactControlsY, fullControlsY, transportTravel).coerceAtLeast(0)
        val artBottom = (controlsY - slider.height * seekSpace).roundToInt().coerceAtLeast(0)

        val compactCoverSize = BiliLayout.listCoverSize.roundToPx()
        val fullCoverSize = minOf(
            (width - pagePadding * 2).coerceAtLeast(0) * 0.90f,
            (artBottom - compactPadding * 2).coerceAtLeast(0) * 0.94f,
        ).roundToInt()
        // 排成上下布局后，封面和底部控件共享同一条边界。
        val coverLimit = lerp(height, artBottom, smoothStep(0.24f, 0.36f, progress))
        val coverSize = lerp(compactCoverSize, fullCoverSize, reflow)
            .coerceIn(0, minOf(coverLimit, (width - 2 * compactPadding).coerceAtLeast(0)))
        val cover = art.measure(Constraints.fixed(coverSize, coverSize))
        val coverX = lerp(compactPadding, (width - coverSize) / 2, reflow)
        val coverY = lerp(miniCenter - coverSize / 2, (artBottom - coverSize) / 2, reflow)
            .coerceIn(0, (coverLimit - coverSize).coerceAtLeast(0))

        layout(width, height) {
            cover.placeRelative(coverX, coverY)
            if (footerReveal > 0f) slider.placeRelative(pagePadding, controlsY - slider.height)
            controls.placeRelative(0, controlsY)
        }
    }
}

@Composable
private fun NowPlayingSeekArea(state: PlaybackState, enabled: Boolean, onSeek: (Long) -> Unit) {
    Column {
        PlaybackSeekBar(
            positionMs = state.positionMs,
            durationMs = state.trackDurationMs,
            onSeek = onSeek,
            isAnimating = state.isPlaying,
            enabled = enabled,
        )
        Spacer(Modifier.height(Spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = TimeUtils.formatDuration(state.positionMs),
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
