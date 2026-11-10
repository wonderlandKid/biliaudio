package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.ui.components.EditorialEmptyRow
import com.wonderlandkid.biliaudio.ui.components.Hairline
import com.wonderlandkid.biliaudio.ui.components.MetaLine
import com.wonderlandkid.biliaudio.ui.components.Overline
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.BiliType
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/**
 * 播放列表面板（v0.29.0 编辑式重设计）。
 *
 * 由「正在播放」页的 ModalBottomSheet 承载（面板本身不画把手/背景，交给 M3 Sheet）：
 * - 标题区：`QUEUE` overline + 衬线标题「播放队列」+ 元信息（N 首 · 当前专辑名）；
 * - 行样式：等宽序号 / 均衡器 + 标题 + 艺术家 · 专辑 + 等宽时长，行间 hairline；
 * - 当前曲目：左侧 accent 2dp 竖线 + accent 标题 + 均衡器，不使用整行卡片底色；
 * - 点击任意行 → [onSelectIndex]（行为与旧版一致：跳转播放并关闭面板，关闭由调用方处理）；
 * - 列表最高 420dp，超出后内部滚动。
 *
 * 视觉上不使用 M3 的 Surface/卡片：所有行直接坐在底部面板的背景上。
 */
@Composable
fun PlaylistPanel(
    state: PlaybackState,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = LocalBiliExtras.current
    val currentEntry = state.queue.getOrNull(state.currentIndex)

    Column(modifier = modifier.fillMaxWidth()) {
        QueueHeader(
            count = state.queue.size,
            albumTitle = currentEntry?.albumTitle,
        )
        Hairline()
        if (state.queue.isEmpty()) {
            EditorialEmptyRow(text = "播放列表为空")
            Spacer(Modifier.height(Spacing.xxl))
        } else {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(
                    items = state.queue,
                    key = { _, entry -> entry.track.id },
                    contentType = { _, _ -> "queueTrack" },
                ) { index, entry ->
                    val isCurrent = index == state.currentIndex
                    TrackRow(
                        title = entry.track.title,
                        subtitle = buildString {
                            if (entry.artist.isNotBlank()) append(entry.artist)
                            if (entry.albumTitle.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append(entry.albumTitle)
                            }
                        },
                        durationMs = entry.durationMs,
                        onClick = { onSelectIndex(index) },
                        index = index,
                        isCurrent = isCurrent,
                        isPlaying = state.isPlaying,
                        modifier = if (isCurrent) {
                            // 当前曲目标记：行最左侧 2dp 强调色竖线（书签式，不做底色块）。
                            Modifier.drawBehind {
                                drawRect(
                                    color = extras.accent,
                                    size = Size(2.dp.toPx(), size.height),
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.xl))
        }
    }
}

/** 面板标题区：overline + 衬线标题 + 元信息（编辑式，不用图标/卡片）。 */
@Composable
private fun QueueHeader(
    count: Int,
    albumTitle: String?,
) {
    val extras = LocalBiliExtras.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = BiliLayout.pageHorizontal,
                end = BiliLayout.pageHorizontal,
                top = Spacing.md,
                bottom = Spacing.md,
            ),
    ) {
        Overline(text = "QUEUE")
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = "播放队列",
            style = BiliType.sectionTitle,
            color = extras.textPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(Spacing.xs))
        MetaLine(
            parts = listOf("$count 首", albumTitle.orEmpty()),
            color = extras.textSecondary,
        )
    }
}
