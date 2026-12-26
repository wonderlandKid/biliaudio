package com.wonderlandkid.biliaudio.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliContentTabs
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.components.horizontalSwipeSwitch
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.EntranceTracker
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.rememberListEntranceModifier
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.TimeUtils

private const val STATS_ENTRANCE_MAX_ITEMS = 12

/** 听歌统计（发现 → 听歌统计）。 */
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val viewModel: StatsViewModel = appViewModel { container ->
        StatsViewModel(
            albumRepository = container.albumRepository,
            statsRepository = container.playbackStatsRepository,
            playbackController = container.playbackController,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    val listEntranceTracker = remember(selectedTab) { EntranceTracker() }
    val labels = listOf("专辑时长", "歌曲次数")
    fun selectTab(index: Int, source: String) {
        val target = index.coerceIn(0, labels.lastIndex)
        if (target == selectedTab) return
        selectedTab = target
        Diag.log(DiagTag.STATS, "tab=${if (target == 0) "album" else "track"} source=$source")
    }

    BiliDetailScaffold(
        onBack = onBack,
        title = "听歌统计",
        modifier = modifier,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .horizontalSwipeSwitch(
                    onSwipeNext = { selectTab(selectedTab + 1, "swipe") },
                    onSwipePrevious = { selectTab(selectedTab - 1, "swipe") },
                ),
        ) {
            StatsSummaryCard(
                totalListenedMs = state.totalListenedMs,
                totalPlayCount = state.totalPlayCount,
                showPlayCount = selectedTab == 1,
            )
            BiliContentTabs(
                labels = labels,
                selectedIndex = selectedTab,
                onSelect = { selectTab(it, "tab") },
            )
            when {
                state.isLoading -> LoadingBox(modifier = Modifier.fillMaxSize())
                selectedTab == 0 -> StatsRankingList(
                    items = state.albumStats,
                    itemKey = { it.album.id },
                    emptyDescription = "播放一些专辑后，这里会按累计收听时长排行。",
                    entranceTracker = listEntranceTracker,
                ) { index, item, modifier ->
                    AlbumStatRow(item, index, modifier, onOpenAlbum)
                }
                else -> StatsRankingList(
                    items = state.trackStats,
                    itemKey = { it.song.track.uid },
                    emptyDescription = "播放一些歌曲后，这里会按播放次数排行。",
                    entranceTracker = listEntranceTracker,
                ) { index, item, modifier ->
                    TrackStatRow(item, index, modifier, state, viewModel::playSong)
                }
            }
        }
    }
}

@Composable
private fun StatsSummaryCard(
    totalListenedMs: Long,
    totalPlayCount: Int,
    showPlayCount: Boolean,
) {
    BiliGroup(
        modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
        ) {
            Text(
                text = if (showPlayCount) "累计播放" else "累计收听",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (showPlayCount) "$totalPlayCount 次" else TimeUtils.formatHumanDuration(totalListenedMs),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}

/** 两条榜单共用的空态、列表外壳与错峰入场。 */
@Composable
private fun <T> StatsRankingList(
    items: List<T>,
    itemKey: (T) -> Any,
    emptyDescription: String,
    entranceTracker: EntranceTracker,
    itemContent: @Composable (index: Int, item: T, modifier: Modifier) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyState(
            title = "还没有听歌数据",
            description = emptyDescription,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = BiliLayout.pageHorizontal,
            end = BiliLayout.pageHorizontal,
            top = Spacing.sm,
            bottom = BiliLayout.pageBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        itemsIndexed(items, key = { _, item -> itemKey(item) }) { index, item ->
            itemContent(
                index,
                item,
                rememberListEntranceModifier(
                    order = index,
                    tracker = entranceTracker,
                    maxItems = STATS_ENTRANCE_MAX_ITEMS,
                ),
            )
        }
    }
}

@Composable
private fun StatsCover(url: Any?) {
    CoverImage(
        url = url,
        modifier = Modifier.size(48.dp),
        cornerRadius = 12.dp,
    )
}

@Composable
private fun AlbumStatRow(item: AlbumListeningUi, index: Int, modifier: Modifier, onOpenAlbum: (Long) -> Unit) {
    TrackRow(
        title = item.album.title,
        subtitle = item.album.artist,
        durationMs = null,
        onClick = { onOpenAlbum(item.album.id) },
        modifier = modifier,
        index = index,
        leading = { StatsCover(item.album.coverModel()) },
        trailing = {
            Text(
                text = TimeUtils.formatHumanDuration(item.listenedMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    )
}

@Composable
private fun TrackStatRow(
    item: TrackPlayUi,
    index: Int,
    modifier: Modifier,
    state: StatsUiState,
    onPlaySong: (TrackWithAlbum) -> Unit,
) {
    TrackRow(
        title = item.song.track.title,
        subtitle = "${item.song.album.artist} · ${item.song.album.title}",
        durationMs = item.song.track.durationMs,
        onClick = { onPlaySong(item.song) },
        modifier = modifier,
        index = index,
        isCurrent = item.song.track.id == state.currentTrackId,
        isPlaying = state.isPlaying,
        leading = { StatsCover(item.song.coverModel()) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${item.playCount} 次",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = TimeUtils.formatHumanDuration(item.listenedMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}
