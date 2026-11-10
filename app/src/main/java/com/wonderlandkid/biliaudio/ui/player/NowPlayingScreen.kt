package com.wonderlandkid.biliaudio.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.player.RepeatMode
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.AlbumArtwork
import com.wonderlandkid.biliaudio.ui.components.AmbientBackdrop
import com.wonderlandkid.biliaudio.ui.components.BiliPagerIndicator
import com.wonderlandkid.biliaudio.ui.components.BiliScrubber
import com.wonderlandkid.biliaudio.ui.components.BiliTransportControls
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.Overline
import com.wonderlandkid.biliaudio.ui.components.TactileIconButton
import com.wonderlandkid.biliaudio.ui.components.VinylRecord
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.rememberArtworkAmbient
import com.wonderlandkid.biliaudio.ui.player.lyrics.NowPlayingLyricsPane
import com.wonderlandkid.biliaudio.ui.theme.ArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils
import kotlinx.coroutines.launch

/** 播放页横向分页：0 = 封面页，1 = 歌词页（左右滑动切换）。 */
private const val COVER_PAGE = 0
private const val LYRICS_PAGE = 1
private const val PAGE_COUNT = 2

/**
 * 正在播放页（v0.29.0 编辑式/空间感重设计）。
 *
 * 空间层次（自下而上）：
 * 1. 封面取色 + 模糊延展的氛围背景（[AmbientBackdrop]）；
 * 2. 透明顶栏（触感圆形按钮）；
 * 3. 左右分页内容：
 *    - 封面页：黑胶唱片从封面右下角探出（播放时匀速旋转），大封面带真实投影；
 *    - 歌词页：与播放页合一的歌词（来源/偏移/逐行高亮）；
 * 4. 固定底部：精致进度条 + 等宽时间 + 实体感运输控件。
 *
 * 与 v0.28.0 相比：保留「封面页 ↔ 歌词页」的交互结构（用户已确认），
 * 但整体视觉语言换成 Editorial + Spatial + Modern Skeuomorphism，不再使用 M3 默认外观。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
    onOpenAlbum: (Long) -> Unit = {},
    viewModel: NowPlayingViewModel = appViewModel { container ->
        NowPlayingViewModel(container.playbackController)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showPlaylist by rememberSaveable { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val entry = state.queue.getOrNull(state.currentIndex)
    val coverModel = entry?.coverModel()
    val ambient = rememberArtworkAmbient(coverModel)

    // 播放错误（含流地址过期重试失败）统一用 Snackbar 提示，展示后清空
    LaunchedEffect(state.error) {
        val error = state.error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(error)
        viewModel.dismissError()
    }

    CompositionLocalProvider(LocalArtworkAmbient provides ambient) {
        Box(modifier = modifier.fillMaxSize()) {
            AmbientBackdrop(
                ambient = ambient,
                coverModel = coverModel,
                modifier = Modifier.fillMaxSize(),
            )
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    Box(modifier = dragModifier) {
                        NowPlayingTopBar(
                            canOpenAlbum = state.currentAlbumId != null,
                            onBack = onBack,
                            onOpenAlbum = { state.currentAlbumId?.let(onOpenAlbum) },
                            onTogglePlaylist = { showPlaylist = true },
                        )
                    }
                    if (state.isLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = ambient.accent,
                            trackColor = Color.Transparent,
                        )
                    }
                    val currentTrack = state.currentTrack
                    if (currentTrack == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyState(
                                title = "还没有正在播放的内容",
                                description = "从专辑或音乐库选择一首歌开始播放",
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Album,
                                        contentDescription = null,
                                        tint = LocalBiliExtras.current.textTertiary,
                                        modifier = Modifier.size(40.dp),
                                    )
                                },
                            )
                        }
                    } else {
                        NowPlayingBody(
                            state = state,
                            entry = entry,
                            ambient = ambient,
                            onSeek = viewModel::seekToTrackPosition,
                            onTogglePlay = viewModel::togglePlayPause,
                            onNext = viewModel::next,
                            onPrevious = viewModel::previous,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleShuffle = viewModel::toggleShuffle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    if (showPlaylist) {
        ModalBottomSheet(
            onDismissRequest = { showPlaylist = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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

/** 透明顶栏：触感圆形按钮 + 中央 overline。 */
@Composable
private fun NowPlayingTopBar(
    canOpenAlbum: Boolean,
    onBack: () -> Unit,
    onOpenAlbum: () -> Unit,
    onTogglePlaylist: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TactileIconButton(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "收起播放页",
            onClick = onBack,
            size = 40.dp,
            iconSize = 22.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Overline(text = "NOW PLAYING", color = LocalBiliExtras.current.textTertiary)
        }
        if (canOpenAlbum) {
            TactileIconButton(
                icon = Icons.Rounded.Album,
                contentDescription = "专辑详情",
                onClick = onOpenAlbum,
                size = 40.dp,
                iconSize = 19.dp,
            )
            Spacer(Modifier.width(Spacing.sm))
        }
        TactileIconButton(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = "播放队列",
            onClick = onTogglePlaylist,
            size = 40.dp,
            iconSize = 19.dp,
        )
    }
}

/** 播放页主体：横向分页（封面/歌词）+ 指示器 + 固定的进度/运输控件。 */
@Composable
private fun NowPlayingBody(
    state: PlaybackState,
    entry: QueueEntry?,
    ambient: ArtworkAmbient,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val extras = LocalBiliExtras.current

    // 歌词页按返回键：先滑回封面页，不直接关播放页。
    BackHandler(enabled = pagerState.currentPage == LYRICS_PAGE) {
        scope.launch { pagerState.animateScrollToPage(COVER_PAGE) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            when (page) {
                LYRICS_PAGE -> NowPlayingLyricsPane(modifier = Modifier.fillMaxSize())
                else -> NowPlayingCoverPage(
                    state = state,
                    entry = entry,
                    ambient = ambient,
                    onOpenLyrics = { scope.launch { pagerState.animateScrollToPage(LYRICS_PAGE) } },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        BiliPagerIndicator(
            pageCount = PAGE_COUNT,
            currentPage = pagerState.currentPage,
            onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            accent = ambient.accent,
            modifier = Modifier.fillMaxWidth(),
        )

        // 固定底部控制区：进度 + 时间 + 运输控件（编辑式排版，等宽数字）
        var dragProgress by remember { mutableStateOf<Float?>(null) }
        val durationMs = state.trackDurationMs.coerceAtLeast(0L)
        val progress = dragProgress
            ?: if (durationMs > 0L) (state.positionMs.toFloat() / durationMs) else 0f
        val displayPositionMs = dragProgress
            ?.let { (it * durationMs).toLong() }
            ?: state.positionMs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.pageHorizontal),
        ) {
            BiliScrubber(
                progress = progress.coerceIn(0f, 1f),
                onSeek = { dragProgress = it },
                onSeekFinished = { fraction ->
                    if (durationMs > 0L) {
                        onSeek((fraction * durationMs).toLong().coerceIn(0L, durationMs))
                    }
                    dragProgress = null
                },
                accent = ambient.accent,
                accentSecondary = ambient.accentSecondary,
                enabled = durationMs > 0L,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = TimeUtils.formatDuration(displayPositionMs),
                    style = BiliType.timecode,
                    color = extras.textSecondary,
                )
                Text(
                    text = TimeUtils.formatDuration(durationMs),
                    style = BiliType.timecode,
                    color = extras.textTertiary,
                )
            }
            BiliTransportControls(
                isPlaying = state.isPlaying,
                isLoading = state.isLoading,
                shuffle = state.shuffle,
                repeatMode = state.repeatMode,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                accent = ambient.accent,
                accentSecondary = ambient.accentSecondary,
                onAccent = extras.onAccent,
                modifier = Modifier.padding(top = Spacing.sm),
            )
            Spacer(Modifier.height(Spacing.md))
        }
    }
}

/**
 * 封面页：黑胶从背后探出 + 大封面 + 编辑式曲目信息。
 *
 * 空间关系：黑胶在右侧靠后（更暗、更大），封面在上层（带投影），形成「唱片在封套里」的层次。
 */
@Composable
private fun NowPlayingCoverPage(
    state: PlaybackState,
    entry: QueueEntry?,
    ambient: ArtworkAmbient,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = LocalBiliExtras.current
    // 入场：轻微放大 + 淡入（spring，不是简单 fade）
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val artworkScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = BiliMotion.expandSpring(),
        label = "artworkEntrance",
    )
    val artworkAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = BiliMotion.HeroEnterMs),
        label = "artworkAlpha",
    )
    Column(
        modifier = modifier.padding(horizontal = BiliLayout.pageHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            // 封面占宽 82%，黑胶容器 = 封面 / 0.82，黑胶在右侧探出
            val artworkSize = minOf(maxWidth * 0.82f, maxHeight * 0.76f)
            val compositionSize = artworkSize / 0.82f
            val vinylSize = compositionSize * 0.94f
            Box(modifier = Modifier.size(compositionSize)) {
                // 切歌时封面做有方向感的位移 + 缩放 + 淡入（前进向右、后退向左），
                // 与背景氛围的交叉淡入一起形成「唱片换片」的连续运动。
                AnimatedContent(
                    targetState = state.currentIndex,
                    transitionSpec = {
                        val forward = targetState >= initialState
                        val enter = slideInHorizontally(
                            animationSpec = tween(
                                durationMillis = 340,
                                easing = BiliMotion.EmphasizedDecelerate,
                            ),
                        ) { width -> if (forward) width / 5 else -width / 5 } +
                            fadeIn(animationSpec = tween(200)) +
                            scaleIn(
                                initialScale = 0.96f,
                                animationSpec = tween(
                                    durationMillis = 340,
                                    easing = BiliMotion.EmphasizedDecelerate,
                                ),
                            )
                        val exit = slideOutHorizontally(
                            animationSpec = tween(
                                durationMillis = 300,
                                easing = BiliMotion.EmphasizedAccelerate,
                            ),
                        ) { width -> if (forward) -width / 8 else width / 8 } +
                            fadeOut(animationSpec = tween(220)) +
                            scaleOut(
                                targetScale = 0.96f,
                                animationSpec = tween(
                                    durationMillis = 300,
                                    easing = BiliMotion.EmphasizedAccelerate,
                                ),
                            )
                        enter togetherWith exit
                    },
                    label = "coverChange",
                    modifier = Modifier.size(compositionSize),
                ) { index ->
                    val queueEntry = state.queue.getOrNull(index)
                    Box(modifier = Modifier.fillMaxSize()) {
                        VinylRecord(
                            ambient = ambient,
                            playing = state.isPlaying && index == state.currentIndex,
                            modifier = Modifier
                                .size(vinylSize)
                                .align(Alignment.CenterEnd)
                                .offset(x = compositionSize * 0.015f),
                        )
                        AlbumArtwork(
                            url = queueEntry?.coverModel(),
                            modifier = Modifier
                                .size(artworkSize)
                                .align(Alignment.CenterStart)
                                .graphicsLayer {
                                    scaleX = artworkScale
                                    scaleY = artworkScale
                                    alpha = artworkAlpha
                                },
                            cornerRadius = 6.dp,
                            elevation = com.wonderlandkid.biliaudio.ui.theme.BiliElevation.artworkHero,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        // 编辑式信息块：艺术家 overline → 衬线曲名 → 专辑名
        Overline(
            text = entry?.artist?.takeIf { it.isNotBlank() } ?: "UNKNOWN ARTIST",
            color = ambient.accent,
            modifier = Modifier.padding(bottom = Spacing.xs),
        )
        Text(
            text = state.currentTrack?.title.orEmpty(),
            style = MaterialTheme.typography.headlineLarge,
            color = extras.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenLyrics),
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = entry?.albumTitle.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = extras.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Spacing.lg))
    }
}
