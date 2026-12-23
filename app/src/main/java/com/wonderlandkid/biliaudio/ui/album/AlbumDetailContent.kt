package com.wonderlandkid.biliaudio.ui.album

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.SectionHeader
import com.wonderlandkid.biliaudio.ui.components.TrackRow
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.layers.CoverGlowBackground
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Dimens
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.rememberAlbumCoverAppearance
import com.wonderlandkid.biliaudio.util.TimeUtils

@Composable
internal fun AlbumDetailContent(
    album: Album,
    tracks: List<Track>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    isThisAlbumPlaying: Boolean,
    resumableSession: AlbumResumeInfo?,
    onResumePlayback: () -> Unit,
    onPlayFromStart: () -> Unit,
    onPlayTrack: (Long) -> Unit,
    onOpenSplitEditor: () -> Unit,
    onOpenTrackNameEditor: () -> Unit,
    onOpenCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMultiPage = tracks.any { it.hasOwnSource }
    val listState = rememberLazyListState()
    // 视差进度：首项可见时按滚动距离 0..1，之后固定为 1（不再生效）。
    val parallax by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 700f).coerceIn(0f, 1f)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Spacing.xxl),
    ) {
        item(key = "hero") {
            AlbumHero(
                album = album,
                trackCount = tracks.size,
                isMultiPage = isMultiPage,
                onOpenCover = onOpenCover,
                parallax = parallax,
            )
        }
        item(key = "actions") {
            AlbumPlayActions(
                resumableSession = resumableSession,
                isThisAlbumPlaying = isThisAlbumPlaying,
                enabled = tracks.isNotEmpty() || !album.isLocal,
                onResumePlayback = onResumePlayback,
                onPlayFromStart = onPlayFromStart,
            )
        }
        item(key = "tracksHeader") {
            AlbumTracksHeader(
                album = album,
                tracks = tracks,
                isMultiPage = isMultiPage,
                onOpenSplitEditor = onOpenSplitEditor,
                onOpenTrackNameEditor = onOpenTrackNameEditor,
            )
        }
        if (tracks.isEmpty()) {
            item(key = "tracksEmpty") {
                EmptyState(
                    title = if (album.isLocal || isMultiPage) "暂无曲目" else "尚未分割",
                    description = if (album.isLocal || isMultiPage) {
                        "该专辑尚未导入曲目。"
                    } else {
                        "整张专辑会按一首歌播放。可编辑分割点添加曲目。"
                    },
                )
            }
        } else {
            itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                TrackRow(
                    title = track.title,
                    subtitle = null,
                    durationMs = track.durationMs,
                    onClick = { onPlayTrack(track.id) },
                    index = index,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}

@Composable
private fun AlbumTracksHeader(
    album: Album,
    tracks: List<Track>,
    isMultiPage: Boolean,
    onOpenSplitEditor: () -> Unit,
    onOpenTrackNameEditor: () -> Unit,
) {
    val editNames = album.isLocal || isMultiPage
    SectionHeader(
        title = "曲目",
        actionLabel = when {
            editNames && tracks.isEmpty() -> null
            album.isLocal -> "编辑曲目名"
            isMultiPage -> "编辑分 P 标题"
            else -> "编辑分割点"
        },
        onAction = if (editNames) onOpenTrackNameEditor else onOpenSplitEditor,
        subtitle = when {
            editNames && tracks.isEmpty() -> "0 首"
            tracks.isEmpty() -> "未分割 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
            else -> "${tracks.size} 首 · 共 ${TimeUtils.formatDuration(album.durationMs)}"
        },
    )
}

@Composable
internal fun AlbumCacheProgress(state: AlbumDetailUiState, onCancel: () -> Unit) {
    val progress = state.cacheProgress
    val fraction = progress?.totalBytes?.takeIf { it > 0L }?.let { total ->
        (progress.downloadedBytes.toFloat() / total).coerceIn(0f, 1f)
    }
    val caption = when {
        state.isCancellingCache -> "正在清理未完成的文件"
        progress == null -> "准备下载…"
        else -> buildString {
            append("第 ${progress.pageIndex} / ${progress.pageCount} 个分 P")
            fraction?.let { append(" · ${(it * 100).toInt()}%") }
            state.cacheRemainingSeconds?.let {
                val remaining = if (it < 60) "$it 秒" else "${(it + 59) / 60} 分钟"
                append(" · 本分 P 约剩 $remaining")
            }
        }
    }
    BiliGroup(
        modifier = Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    when {
                        state.isCancellingCache -> "正在取消…"
                        state.cacheIsUpgrade -> "正在升级 Hi-Res 缓存"
                        else -> "正在缓存音频"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onCancel, enabled = !state.isCancellingCache) { Text("取消") }
        }
        if (fraction == null || state.isCancellingCache) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** 大封面 + 专辑元信息。 */
@Composable
private fun AlbumHero(
    album: Album,
    trackCount: Int,
    isMultiPage: Boolean,
    onOpenCover: () -> Unit,
    parallax: Float,
) {
    val cover = rememberAlbumCoverAppearance(album.coverModel())
    Box(Modifier.fillMaxWidth()) {
        CoverGlowBackground(cover, opacity = 1f, modifier = Modifier.matchParentSize(), fadeEdges = true)
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .aspectRatio(1f)
                    // 视差时封面会放大并下移，必须裁在圆角容器内，否则会溢出压到标题。
                    .clip(RoundedCornerShape(Dimens.heroCorner))
                    .clickable(onClick = onOpenCover),
            ) {
                CoverImage(
                    // 支持用户自定义本地封面（album.coverModel() 优先本地 File，回退 B 站 URL）
                    url = album.coverModel(),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // v0.75.0：滚动视差——放大 18% 抵消下移，保证上下都不露空隙。
                            val scale = 1f + 0.18f * parallax
                            scaleX = scale
                            scaleY = scale
                            translationY = size.height * 0.05f * parallax
                        },
                    cornerRadius = Dimens.heroCorner,
                )
            }
            Spacer(Modifier.height(Spacing.xl))
            Text(
                text = album.title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.md))
            AlbumMetadataChips(album, trackCount, isMultiPage)
        }
    }
}

@Composable
private fun AlbumMetadataChips(
    album: Album,
    trackCount: Int,
    isMultiPage: Boolean,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (album.isLocal) {
            MetadataChip(text = "本地专辑")
        } else {
            BvidChip(album.bvid)
        }
        if (isMultiPage) {
            MetadataChip(text = "${album.pageCount} 个分 P")
        } else if (album.pageCount > 1) {
            MetadataChip(text = "P${album.page}/${album.pageCount}")
        }
        MetadataChip(
            text = if (trackCount == 0) {
                "未分割 · ${TimeUtils.formatDuration(album.durationMs)}"
            } else {
                "$trackCount 首 · ${TimeUtils.formatDuration(album.durationMs)}"
            },
        )
    }
}

@Composable
private fun BvidChip(bvid: String) {
    val context = LocalContext.current
    TextButton(onClick = {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@TextButton
        clipboard.setPrimaryClip(ClipData.newPlainText("BV 号", bvid))
        // Android 13 起系统会显示复制预览。
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(context, "已复制 BV 号", Toast.LENGTH_SHORT).show()
        }
    }) {
        Text(bvid, style = MaterialTheme.typography.labelMedium)
        Icon(
            Icons.Rounded.ContentCopy,
            contentDescription = "复制 BV 号",
            modifier = Modifier.padding(start = Spacing.xs).size(16.dp),
        )
    }
}

@Composable
private fun MetadataChip(text: String) {
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs + 2.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun AlbumPlayActions(
    resumableSession: AlbumResumeInfo?,
    isThisAlbumPlaying: Boolean,
    enabled: Boolean,
    onResumePlayback: () -> Unit,
    onPlayFromStart: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (resumableSession != null) {
            Text(
                text = albumResumeCaption(resumableSession),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                ExpressivePlayButton(
                    label = "继续播放",
                    icon = Icons.Rounded.PlayArrow,
                    enabled = enabled,
                    onClick = onResumePlayback,
                    modifier = Modifier.weight(1f),
                )
                ExpressivePlayButton(
                    label = "从头播放",
                    icon = Icons.Rounded.Replay,
                    enabled = enabled,
                    onClick = onPlayFromStart,
                    tonal = true,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            ExpressivePlayButton(
                label = if (isThisAlbumPlaying) "重新播放" else "播放全部",
                icon = Icons.Rounded.PlayArrow,
                enabled = enabled,
                onClick = onPlayFromStart,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal fun albumResumeCaption(session: AlbumResumeInfo): String {
    val position = session.positionMs?.takeIf { it > 0L }
    return when {
        session.active -> "当前队列 · 《${session.trackTitle}》"
        position != null -> "上次听到《${session.trackTitle}》 · ${TimeUtils.formatDuration(position)}"
        else -> "上次听到《${session.trackTitle}》"
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressivePlayButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
) {
    val height = ButtonDefaults.MediumContainerHeight
    val content: @Composable RowScope.() -> Unit = {
        Icon(icon, null, Modifier.size(ButtonDefaults.iconSizeFor(height)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(
            text = label,
            style = ButtonDefaults.textStyleFor(height),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val buttonModifier = modifier.heightIn(min = height)
    if (tonal) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            modifier = buttonModifier,
            shapes = ButtonDefaults.shapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
            content = content,
        )
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = buttonModifier,
            shapes = ButtonDefaults.shapesFor(height),
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
            content = content,
        )
    }
}
