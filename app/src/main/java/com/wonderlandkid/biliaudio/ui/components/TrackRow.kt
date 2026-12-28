package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

/**
 * 歌曲行。用于专辑详情、音乐库列表、搜索结果。
 */
@Composable
fun TrackRow(
    title: String,
    subtitle: String?,
    durationMs: Long?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    index: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    selected: Boolean? = null,
) {
    val titleColor =
        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.combinedClickable(
                role = Role.Button,
                onClickLabel = if (selected == null) "播放曲目" else "切换选择",
                onLongClickLabel = onLongClickLabel ?: if (onLongClick != null) "更多操作" else null,
                onLongClick = onLongClick,
                onClick = onClick,
            ))
            .then(
                if (isCurrent) Modifier.semantics {
                    stateDescription = if (isPlaying) "当前曲目，正在播放" else "当前曲目，已暂停"
                } else Modifier,
            )
            // 无副标题时保持 48dp 最小触控高度。
            .heightIn(min = 48.dp)
            .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = BiliLayout.groupItemVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        // 编号与动条共用同一列。榜单有封面时始终保留排名。
        if (index != null) {
            val number = (index + 1).toString()
            val width = with(LocalDensity.current) { maxOf(24, number.length * 8).sp.toDp().coerceAtLeast(24.dp) }
            Box(Modifier.width(width), contentAlignment = Alignment.Center) {
                if (isCurrent && leading == null) PlayingIndicator(isPlaying)
                else Text(
                    text = number,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (leading != null) {
            Box(contentAlignment = Alignment.Center) {
                leading()
                if (isCurrent) PlayingIndicator(isPlaying)
            }
        } else if (index == null && isCurrent) {
            PlayingIndicator(isPlaying)
        } else if (index == null) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected != null) {
            androidx.compose.material3.Checkbox(selected, onCheckedChange = null)
        } else if (trailing != null) {
            trailing()
        } else if (durationMs != null) {
            Text(
                text = TimeUtils.formatDuration(durationMs),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = if (isCurrent) titleColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * 正在播放的均衡器指示器：
 * - 播放中：三根柱子错峰起伏；
 * - 暂停：保留静态柱，避免暂停后当前曲目突然消失成序号（列表里“看不出在播哪首”）。
 */
@Composable
internal fun PlayingIndicator(isPlaying: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    if (!isPlaying) {
        EqualizerBars(
            color = color.copy(alpha = 0.7f),
            heights = listOf(0.42f, 0.65f, 0.5f),
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "playingIndicator")
    val h1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar1",
    )
    val h2 by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar2",
    )
    val h3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar3",
    )
    EqualizerBars(color = color, heights = listOf(h1, h2, h3))
}

@Composable
private fun EqualizerBars(
    color: Color,
    heights: List<Float>,
) {
    Row(
        modifier = Modifier.size(20.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction.coerceIn(0.15f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}

/** 音乐库中的歌曲行：显示所属专辑 + 时长。 */
@Composable
fun SongRow(
    song: TrackWithAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
) {
    TrackRow(
        title = song.track.title,
        subtitle = song.album.artist + " · " + song.album.title,
        durationMs = song.track.durationMs,
        onClick = onClick,
        modifier = modifier,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        trailing = trailing,
        selected = selected,
        onLongClick = onLongClick,
        leading = {
            CoverImage(
                url = song.coverModel(),
                modifier = Modifier.size(BiliLayout.listCoverSize),
                cornerRadius = BiliLayout.listCoverCorner,
            )
        },
    )
}
