package com.wonderlandkid.biliaudio.ui.player.lyrics

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 用户手动滚动后暂停自动滚动的时长。 */
private const val AUTO_SCROLL_PAUSE_MS = 3_000L

/** 判断当前行是否已居中/居中的容差（像素）。 */
private const val CENTER_TOLERANCE_PX = 1f

/** 点击其他句后等待 seek 位置更新的最长跟随等待时间。 */
private const val SEEK_FOLLOW_PENDING_MS = 1_000L

internal const val LYRIC_LIST_TEST_TAG = "lyrics_list"

/**
 * 有时间轴的歌词列表：逐行高亮 + 逐字推进 + 平滑自动滚动 + 点行跳转。
 *
 * 状态：加载中 / 无歌词 / 已关闭 / 有时间轴 / 纯文本。
 * 「Apple Music 感」的三个关键点：
 * 1. 自动滚动用长缓出曲线（[BiliMotion.LyricsScrollMs]）而不是短促跳转，切行时从当前位置平滑重定向；
 * 2. 固定字重只变透明度：当前行 200ms 进入 / 350ms 退出，逐字行按真实词时序柔和扫光；
 * 3. 上下边缘用渐变遮罩让歌词自然淡出，不出现生硬截断。
 */
@Composable
internal fun SyncedLyricsContent(
    timeline: LyricsTimeline,
    currentTimeProvider: () -> Long,
    onSeekToLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    returnRequest: Int = 0,
    onReturnStateChange: (LyricReturnButtonState) -> Unit = {},
    autoScrollPauseMs: Long = AUTO_SCROLL_PAUSE_MS,
) {
    val latestTimeProvider = rememberUpdatedState(currentTimeProvider)
    val frameTime = remember(timeline) { mutableLongStateOf(currentTimeProvider()) }

    // 帧级时间：只在歌词区可见/组合期间运行；值不变（暂停）时不会触发任何重组。
    // 250ms 播放 tick 之间的插值由上游 LyricsClock 完成，这里只做帧级采样，不再重复插值。
    LaunchedEffect(timeline, frameTime) {
        while (true) {
            withFrameNanos { }
            val value = latestTimeProvider.value()
            if (value != frameTime.longValue) frameTime.longValue = value
        }
    }

    val playingIndex = remember(timeline) {
        derivedStateOf { timeline.indexAt(frameTime.longValue) }
    }
    SyncedLyricsList(
        timeline = timeline,
        frameTime = frameTime,
        playingIndexState = playingIndex,
        onSeekToLine = onSeekToLine,
        modifier = modifier,
        returnRequest = returnRequest,
        onReturnStateChange = onReturnStateChange,
        autoScrollPauseMs = autoScrollPauseMs,
    )
}

@Composable
internal fun SyncedLyricsList(
    timeline: LyricsTimeline,
    frameTime: State<Long>,
    playingIndexState: State<Int>,
    onSeekToLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    returnRequest: Int = 0,
    onReturnStateChange: (LyricReturnButtonState) -> Unit = {},
    autoScrollPauseMs: Long = AUTO_SCROLL_PAUSE_MS,
) {
    val sortedLines = timeline.lines
    val listState = rememberLazyListState()
    val playingIndex by playingIndexState
    val latestOnReturnStateChange = rememberUpdatedState(onReturnStateChange)
    val latestReturnRequest = rememberUpdatedState(returnRequest)
    val scope = rememberCoroutineScope()

    // 手动浏览持续到松手且惯性停止后 3s；真实 DragInteraction 区分用户与自动滚动。
    var manualBrowsing by remember { mutableStateOf(false) }
    var userDragging by remember { mutableStateOf(false) }
    var browseSession by remember { mutableIntStateOf(0) }
    var initialCentered by remember(timeline) { mutableStateOf(false) }
    var pendingSeekIndex by remember { mutableStateOf<Int?>(null) }
    var returnJob by remember { mutableStateOf<Job?>(null) }
    var lastHandledReturnRequest by remember { mutableIntStateOf(0) }
    val browseProgress = rememberLyricEmphasis(manualBrowsing)

    LaunchedEffect(timeline) {
        returnJob?.cancel()
        returnJob = null
        manualBrowsing = false
        userDragging = false
        pendingSeekIndex = null
        lastHandledReturnRequest = latestReturnRequest.value
        browseSession++
    }

    DisposableEffect(Unit) {
        onDispose { returnJob?.cancel() }
    }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    returnJob?.cancel()
                    returnJob = null
                    pendingSeekIndex = null
                    userDragging = true
                    browseSession++
                    if (!manualBrowsing) {
                        manualBrowsing = true
                        Diag.log("Lyrics", "browse enter pauseMs=$autoScrollPauseMs")
                    }
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    userDragging = false
                }
            }
        }
    }

    LaunchedEffect(listState, browseSession, manualBrowsing) {
        if (!manualBrowsing) return@LaunchedEffect
        snapshotFlow { userDragging || listState.isScrollInProgress }
            .collectLatest { scrolling ->
                if (scrolling) return@collectLatest
                delay(autoScrollPauseMs)
                if (!manualBrowsing) return@collectLatest
                manualBrowsing = false
                Diag.log("Lyrics", "browse exit resume-follow")
            }
    }

    LaunchedEffect(playingIndex, pendingSeekIndex) {
        val pending = pendingSeekIndex ?: return@LaunchedEffect
        if (playingIndex == pending) {
            pendingSeekIndex = null
            return@LaunchedEffect
        }
        delay(SEEK_FOLLOW_PENDING_MS)
        if (pendingSeekIndex == pending) pendingSeekIndex = null
    }

    LaunchedEffect(listState, timeline) {
        snapshotFlow {
            LyricFollowTarget(
                playingIndex = playingIndex,
                browsing = manualBrowsing,
                pendingSeekIndex = pendingSeekIndex,
            )
        }.distinctUntilChanged().collectLatest { target ->
            if (target.browsing) return@collectLatest
            val index = target.pendingSeekIndex ?: target.playingIndex
            if (index < 0 || index !in sortedLines.indices) return@collectLatest
            try {
                if (!initialCentered) {
                    // 首次进入：直接精确居中，避免从列表顶部动画飞过来的廉价感。
                    initialCentered = true
                    listState.centerOnItemImmediately(index)
                } else {
                    listState.animateCenterItem(index)
                }
            } catch (e: CancellationException) {
                // 用户手势抢占滚动动画 / 本 effect 被新的行变化取消，都是正常取消；
                // 只有整个 effect 真的被销毁时才向上抛（ensureActive 判断）。
                currentCoroutineContext().ensureActive()
            }
        }
    }

    LaunchedEffect(returnRequest) {
        if (returnRequest <= lastHandledReturnRequest) return@LaunchedEffect
        lastHandledReturnRequest = returnRequest
        val targetIndex = playingIndex
        if (!manualBrowsing || targetIndex !in sortedLines.indices) return@LaunchedEffect
        returnJob?.cancel()
        returnJob = scope.launch {
            Diag.log("Lyrics", "return to current index=$targetIndex")
            listState.animateCenterItemSmooth(targetIndex)
            if (manualBrowsing) {
                manualBrowsing = false
                Diag.log("Lyrics", "return to current done follow")
            }
        }
    }

    val returnState by remember(listState, timeline) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            lyricReturnButtonState(
                currentIndex = playingIndex,
                browsing = manualBrowsing,
                firstVisibleIndex = visible.firstOrNull()?.index,
                lastVisibleIndex = visible.lastOrNull()?.index,
                currentVisible = visible.any { it.index == playingIndex },
            )
        }
    }
    var lastReportedReturnState by remember { mutableStateOf(LyricReturnButtonState.Hidden) }
    LaunchedEffect(returnState) {
        val state = returnState
        latestOnReturnStateChange.value(state)
        if (state != lastReportedReturnState) {
            if (state != LyricReturnButtonState.Hidden) {
                Diag.log(
                    "Lyrics",
                    "return button show dir=${if (state == LyricReturnButtonState.CurrentAbove) "up" else "down"}",
                )
            } else {
                Diag.log("Lyrics", "return button hide")
            }
            lastReportedReturnState = state
        }
    }

    SyncedLyricsListBody(
        listState = listState,
        sortedLines = sortedLines,
        frameTime = frameTime,
        playingIndex = playingIndex,
        browseProgress = browseProgress,
        onLineClick = { index, line ->
            if (manualBrowsing) {
                returnJob?.cancel()
                returnJob = null
                manualBrowsing = false
                pendingSeekIndex = index
                Diag.log("Lyrics", "browse exit line-seek")
            } else {
                pendingSeekIndex = null
            }
            onSeekToLine(line.time)
        },
        modifier = modifier,
    )
}

@Composable
private fun SyncedLyricsListBody(
    listState: LazyListState,
    sortedLines: List<LyricItem>,
    frameTime: State<Long>,
    playingIndex: Int,
    browseProgress: State<Float>,
    onLineClick: (Int, LyricItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 上下各 35% 的 contentPadding：当前行滚动到视口中间时，上下仍能看到前后几行。
        val verticalPadding = maxHeight * 0.35f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(LYRIC_LIST_TEST_TAG)
                    .lyricsEdgeFade(),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = verticalPadding,
                    bottom = verticalPadding,
                ),
            ) {
                itemsIndexed(
                    items = sortedLines,
                    key = { index, line -> "$index:${line.key}" },
                    contentType = { _, line -> if (line is LyricItem.WordsLyric) "words" else "normal" },
                ) { index, line ->
                    LyricLineRow(
                        line = line,
                        currentTimeState = frameTime,
                        isActive = index == playingIndex,
                        onClick = { onLineClick(index, line) },
                        browseProgress = browseProgress,
                    )
                }
            }
        }
    }
}

private data class LyricFollowTarget(
    val playingIndex: Int,
    val browsing: Boolean,
    val pendingSeekIndex: Int?,
)

// ---------------------------------------------------------------------------
// 自动滚动工具
// ---------------------------------------------------------------------------

private suspend fun LazyListState.centerOnItemImmediately(index: Int) {
    scrollToItem(index)
    awaitVisibleItem(index)?.let { item ->
        val distance = centerDistance(item)
        if (abs(distance) >= CENTER_TOLERANCE_PX) scrollBy(distance)
    }
}

/**
 * 平滑滚动把目标行带到视口中间（Apple Music 手感）。
 *
 * - 目标不在可见范围内时先瞬移再微调（避免长距离飞滚）；
 * - 可见时用长缓出曲线 [BiliMotion.LyricsScrollMs]，并且在切行很快时由外层 collectLatest
 *   取消上一条动画、从当前位置继续，视觉上是一段连续的减速滑动。
 */
private suspend fun LazyListState.animateCenterItem(index: Int) {
    val visible = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (visible != null) {
        animateCenterDistance(centerDistance(visible))
        return
    }
    scrollToItem(index)
    val settled = awaitVisibleItem(index) ?: return
    animateCenterDistance(centerDistance(settled))
}

/** 点击「回到当前歌词」：目标在远处时也先平滑滚动到视口，再居中，不瞬移。 */
private suspend fun LazyListState.animateCenterItemSmooth(index: Int) {
    val visible = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (visible != null) {
        animateCenterDistance(centerDistance(visible))
        return
    }
    animateScrollToItem(index)
    val settled = awaitVisibleItem(index) ?: return
    animateCenterDistance(centerDistance(settled))
}

private suspend fun LazyListState.animateCenterDistance(distance: Float) {
    if (abs(distance) >= CENTER_TOLERANCE_PX) {
        animateScrollBy(
            value = distance,
            animationSpec = tween(
                durationMillis = BiliMotion.LyricsScrollMs,
                easing = BiliMotion.Emphasized,
            ),
        )
    }
}

/** 等待目标行完成一次布局并出现在 visibleItemsInfo 里（最多 500ms）。 */
private suspend fun LazyListState.awaitVisibleItem(index: Int): LazyListItemInfo? =
    withTimeoutOrNull(500L) {
        snapshotFlow { layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } }
            .first { it != null }
    }

/** 目标行中心与视口中心的滚动距离（正数 = 需要向前滚动）。 */
private fun LazyListState.centerDistance(item: LazyListItemInfo): Float {
    val info = layoutInfo
    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    val itemCenter = item.offset + item.size / 2f
    return itemCenter - viewportCenter
}

// ---------------------------------------------------------------------------
// 视觉辅助
// ---------------------------------------------------------------------------

/**
 * 歌词上下边缘渐隐遮罩：用 DstIn 让绘制内容按渐变透明度淡出，
 * 不依赖背景色（播放页是渐变背景，不能用 surface 色块盖）。
 */
private fun Modifier.lyricsEdgeFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val soft = Color.Black.copy(alpha = 0.25f)
        val mask = Brush.verticalGradient(
            0f to Color.Transparent, 0.04f to soft, 0.12f to Color.Black,
            0.86f to Color.Black, 0.96f to soft, 1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = mask, blendMode = BlendMode.DstIn)
        }
    }
