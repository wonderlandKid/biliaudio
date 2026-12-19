package com.wonderlandkid.biliaudio.ui.player.lyrics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.lyrics.LyricsClock
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.player.lyrics.LyricsPlaybackState
import com.wonderlandkid.biliaudio.player.lyrics.boundLineSeek
import com.wonderlandkid.biliaudio.player.lyrics.matchesPlayback
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.template.BiliSnackbarHost
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.abs

/**
 * 播放页内嵌歌词（「正在播放」左右滑动切换的第二页）。
 *
 * 结构（扁平 Material 3，沿用播放页主题色渐变背景，不使用毛玻璃/液态玻璃）：
 * - 紧凑头部：曲名/艺术家 + 歌词来源入口 + 歌词偏移入口；
 * - 中部：歌词区（上下渐隐遮罩 + 当前行高亮居中 + 逐字推进 + 平滑自动滚动 + 点行跳转）；
 * - 状态：加载中 / 无歌词（重新搜索、导入本地）/ 已关闭歌词（恢复）/ 纯文本歌词（静态展示）；
 * - 弹层：来源面板 [LyricsSourceSheet]、偏移面板 [LyricsOffsetSheet]。
 *
 * 歌词与队列、封面平级，返回由 PlayerSurfaceLayer 统一收起。
 */
@Composable
internal fun NowPlayingLyricsPane(
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val session = container.currentLyrics
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 页面可见（STARTED）时才成为消费者：Home/锁屏/收起后停止加载，桌面歌词也未开启时不为切歌搜索。
    LifecycleStartEffect(session) {
        val handle = session.acquire()
        onStopOrDispose { handle.close() }
    }
    val state by session.uiState.collectAsStateWithLifecycle()
    val playback by session.playback.collectAsStateWithLifecycle()
    val stateMatchesPlayback = state.matchesPlayback(playback)
    val displayedParsed = state.parsed.takeIf { stateMatchesPlayback }
    val parsed = displayedParsed
    val showLoading = (playback.trackId != 0L && !stateMatchesPlayback) ||
        state.isLoading ||
        (state.isSearching && parsed == null && !state.suppressed)
    val showSyncedLyrics = !showLoading && !state.suppressed &&
        parsed != null && parsed.isSynced && parsed.lines.isNotEmpty()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSourceSheet by rememberSaveable { mutableStateOf(false) }
    var showOffsetSheet by rememberSaveable { mutableStateOf(false) }
    var returnToCurrentState by remember { mutableStateOf(LyricReturnButtonState.Hidden) }
    var returnToCurrentRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(displayedParsed, showSyncedLyrics) {
        returnToCurrentState = LyricReturnButtonState.Hidden
    }
    val timeline = remember(displayedParsed) {
        displayedParsed?.let { LyricsTimeline.of(it.lines) } ?: LyricsTimeline.Empty
    }
    val lyricTimeProvider = rememberLyricTimeProvider(
        playback = playback,
        delayMs = state.delayMs,
        resetKey = timeline,
    )
    // 离散事件（seek/循环等）低频记录，便于排查歌词定位；普通进度 tick 不记录。
    LaunchedEffect(playback.trackId, playback.positionDiscontinuitySeq) {
        if (playback.positionDiscontinuitySeq == 0L) return@LaunchedEffect
        Diag.log(
            "Lyrics",
            "clock reanchor seq=${playback.positionDiscontinuitySeq} pos=${playback.positionMs}",
        )
    }
    val boundSeekToLine = remember(session, state.trackId) { boundLineSeek(session, state.trackId) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        session.consumeMessage()
    }

    val startLocalImport = rememberLyricsLocalImporter(session, context, scope)

    // 歌词来源 / 偏移调整：从头部移到右下角，做成与播放列表入口同高度的浮动按钮组，
    // 不再占用歌词顶部空间（曲名/艺术家由播放页顶部统一显示）。
    val openSource = {
        showSourceSheet = true
        // 候选列表不随歌词快照持久化：打开面板时补齐在线候选，避免误显示「暂无候选」
        if (state.candidates.isEmpty() && !state.isSearching) {
            session.searchOnline(manual = false)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    showLoading -> {
                        LyricsLoadingState()
                    }

                    state.suppressed -> {
                        LyricsSuppressedState(onRestore = session::restoreAuto)
                    }

                    parsed != null && parsed.lines.isNotEmpty() -> {
                        if (parsed.isSynced) {
                            SyncedLyricsContent(
                                timeline = timeline,
                                currentTimeProvider = lyricTimeProvider,
                                onSeekToLine = boundSeekToLine,
                                returnRequest = returnToCurrentRequest,
                                onReturnStateChange = { returnToCurrentState = it },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            PlainLyricsContent(
                                lines = parsed.lines,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    else -> {
                        LyricsEmptyState(
                            title = state.errorMessage ?: "暂无歌词",
                            description = state.searchError
                                ?: "可以重新搜索在线歌词，或导入本地 LRC / YRC / TTML 文件",
                            isSearching = state.isSearching,
                            onSearch = { session.searchOnline() },
                            onImportLocal = { startLocalImport() },
                        )
                    }
                }
                BiliSnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    bottomInset = Spacing.sm,
                )
            }
        }

        // 底部浮动控件：左下回顾当前句（仅浏览离开视口时出现），右下歌词来源/时间偏移。
        LyricsPaneBottomControls(
            returnState = if (showSyncedLyrics) returnToCurrentState else LyricReturnButtonState.Hidden,
            onReturnClick = {
                if (showSyncedLyrics && returnToCurrentState != LyricReturnButtonState.Hidden) {
                    returnToCurrentRequest++
                }
            },
            offsetEnabled = displayedParsed != null,
            offsetText = formatLyricOffset(if (stateMatchesPlayback) state.delayMs else 0L),
            onOpenSource = openSource,
            onOpenOffset = { showOffsetSheet = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (showSourceSheet) {
        LyricsSourceSheet(
            state = state,
            onSelectCandidate = { candidate ->
                session.selectCandidate(candidate)
                showSourceSheet = false
            },
            onSearchOnline = { session.searchOnline() },
            onImportLocal = {
                showSourceSheet = false
                startLocalImport()
            },
            onSuppress = {
                session.suppress()
                showSourceSheet = false
            },
            onUseLocal = {
                session.useLocal()
                showSourceSheet = false
            },
            onUseOnline = {
                session.useOnline()
                showSourceSheet = false
            },
            onRestoreAuto = {
                session.restoreAuto()
                showSourceSheet = false
            },
            onDismiss = { showSourceSheet = false },
        )
    }
    if (showOffsetSheet) {
        LyricsOffsetSheet(
            delayMs = state.delayMs,
            onAdjust = session::adjustOffset,
            onReset = session::resetOffset,
            onDismiss = { showOffsetSheet = false },
        )
    }
}

@Composable
private fun LyricsPaneBottomControls(
    returnState: LyricReturnButtonState,
    onReturnClick: () -> Unit,
    offsetEnabled: Boolean,
    offsetText: String,
    onOpenSource: () -> Unit,
    onOpenOffset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LyricsBottomControls(
        returnState = returnState,
        onReturnClick = onReturnClick,
        modifier = modifier,
    ) {
        LyricsActionSurface(
            onClick = onOpenSource,
            contentDescription = "歌词来源",
        ) {
            Icon(
                imageVector = Icons.Rounded.Lyrics,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                text = "歌词来源",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LyricsActionSurface(
            onClick = onOpenOffset,
            enabled = offsetEnabled,
            contentDescription = "歌词时间偏移",
        ) {
            Text(
                text = offsetText,
                style = MaterialTheme.typography.labelMedium,
                color = if (offsetEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 播放时间：250ms 状态 tick 之间按真实经过时间插值，保证逐字歌词平滑推进
// ---------------------------------------------------------------------------

/**
 * 返回「当前歌词时间（已叠加偏移）」提供器。
 *
 * 播放引擎每 250ms 才更新一次 positionMs；逐字高亮需要更平滑的位置，因此在两次 tick 之间
 * 按真实经过时间线性插值（这是进度显示，不是自动动画，暂停时精确回到状态里的位置）。
 */
@Composable
private fun rememberLyricTimeProvider(
    playback: LyricsPlaybackState,
    delayMs: Long,
    resetKey: Any?,
): () -> Long {
    val clock = remember(playback.trackId, resetKey) { LyricsClock() }
    val latestPlayback = rememberUpdatedState(playback)
    val latestDelay = rememberUpdatedState(delayMs)
    return remember(clock) {
        {
            val current = latestPlayback.value
            clock.effectiveTimeMs(
                positionMs = current.positionMs,
                isPlaying = current.isPlaying,
                delayMs = latestDelay.value,
                durationMs = current.trackDurationMs,
                positionDiscontinuitySeq = current.positionDiscontinuitySeq,
            )
        }
    }
}

/** 格式化歌词偏移展示：`+0.3s` / `-0.5s` / `0.0s`（正数 = 歌词提前显示）。 */
internal fun formatLyricOffset(delayMs: Long): String {
    if (delayMs == 0L) return "0.0s"
    val sign = if (delayMs > 0L) "+" else "-"
    return String.format(java.util.Locale.US, "%s%.1fs", sign, abs(delayMs) / 1000.0)
}
