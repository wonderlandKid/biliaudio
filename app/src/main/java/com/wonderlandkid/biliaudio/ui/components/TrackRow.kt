package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.luminance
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val titleColor =
        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "播放曲目", onClick = onClick)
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
        // 有封面时播放指示叠在封面上，否则占用序号的位置。
        if (index != null && (leading != null || !isCurrent)) {
            Text(
                text = (index + 1).toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 24.dp),
            )
        }
        if (leading != null) {
            Box {
                leading()
                if (isCurrent) {
                    val surface = MaterialTheme.colorScheme.surface
                    val onSurface = MaterialTheme.colorScheme.onSurface
                    val indicatorColor = if (surface.luminance() >= onSurface.luminance()) {
                        surface
                    } else {
                        onSurface
                    }
                    Box(
                        modifier = Modifier.align(Alignment.Center),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 封面明暗不定：取主题较亮语义色配细描边，去掉主题色圆底后深浅封面都能分辨。
                        PlayingIndicator(
                            isPlaying = isPlaying,
                            color = indicatorColor,
                            outlineColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        } else if (isCurrent) {
            PlayingIndicator(isPlaying, MaterialTheme.colorScheme.primary)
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
        if (trailing != null) {
            trailing()
        } else if (durationMs != null) {
            Text(
                text = TimeUtils.formatDuration(durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun PlayingIndicator(
    isPlaying: Boolean,
    color: Color,
    outlineColor: Color? = null,
) {
    if (!isPlaying) {
        EqualizerBars(
            color = color.copy(alpha = 0.7f),
            heights = listOf(0.42f, 0.65f, 0.5f),
            outlineColor = outlineColor,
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
    EqualizerBars(color = color, heights = listOf(h1, h2, h3), outlineColor = outlineColor)
}

@Composable
private fun EqualizerBars(
    color: Color,
    heights: List<Float>,
    outlineColor: Color? = null,
) {
    Row(
        modifier = Modifier.size(20.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEach { fraction ->
            val shape = RoundedCornerShape(2.dp)
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction.coerceIn(0.15f, 1f))
                    .clip(shape)
                    .background(color)
                    .then(
                        if (outlineColor != null) {
                            Modifier.border(1.dp, outlineColor, shape)
                        } else {
                            Modifier
                        },
                    ),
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
        leading = {
            CoverImage(
                url = song.coverModel(),
                modifier = Modifier.size(BiliLayout.listCoverSize),
                cornerRadius = BiliLayout.listCoverCorner,
            )
        },
    )
}
