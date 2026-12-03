package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.BiliFolderRow
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.library.LetterIndex
import com.wonderlandkid.biliaudio.ui.library.UNKNOWN_ARTIST
import com.wonderlandkid.biliaudio.ui.library.normalizedArtistName
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 缓存管理页（设置 → 存储）。
 *
 * 按艺术家展开设备上的缓存专辑，每张专辑汇总分 P 数、总大小、档位和更新时间，
 * 并支持逐条删除或清空全部。
 */
@Composable
fun CacheManagementScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: CacheManagementViewModel = appViewModel { container ->
        CacheManagementViewModel(
            cacheRepository = container.audioCacheRepository,
            albumRepository = container.albumRepository,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var expandedArtists by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val artists = remember(state.items) {
        val groups = state.items.groupBy { it.album?.artist.orEmpty().normalizedArtistName() }
        LetterIndex.sections(groups.entries.toList()) { it.key }.flatMap { it.items }
            .sortedBy { it.key == UNKNOWN_ARTIST }
    }
    var detailsItem by remember { mutableStateOf<CachedItemUi?>(null) }
    var pendingDelete by remember { mutableStateOf<CachedItemUi?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    BiliDetailScaffold(
        onBack = onBack,
        title = "缓存管理",
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) { innerPadding ->
        val body = Modifier.fillMaxSize().padding(innerPadding)
        when {
            state.isLoading -> LoadingBox(body)

            state.loadFailed && state.items.isEmpty() -> EmptyState(
                title = "无法读取缓存",
                modifier = body,
                actionLabel = "重试",
                onAction = viewModel::reload,
            )

            state.items.isEmpty() -> EmptyState(
                title = "还没有缓存",
                description = "在专辑详情 → 更多菜单里缓存整张专辑音频，离线也能听。",
                modifier = body,
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> LazyColumn(
                modifier = body,
                contentPadding = PaddingValues(
                    start = BiliLayout.pageHorizontal,
                    end = BiliLayout.pageHorizontal,
                    top = Spacing.sm,
                    bottom = BiliLayout.pageBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                item(key = "summary") {
                    CacheSummaryCard(
                        count = state.items.size,
                        totalBytes = state.totalBytes,
                        isClearing = state.isClearing,
                        onClearAll = { showClearConfirm = true },
                    )
                }
                artists.forEach { (artist, albums) ->
                    val expanded = artist in expandedArtists
                    item(key = "artist:$artist", contentType = "cache_artist") {
                        BiliFolderRow(
                            title = artist,
                            subtitle = "${albums.size} 张专辑 · ${formatBytes(context, albums.sumOf { it.summary.bytes })}",
                            icon = Icons.Rounded.Person,
                            expanded = expanded,
                            onClick = {
                                expandedArtists = ArrayList(
                                    if (expanded) expandedArtists - artist else expandedArtists + artist,
                                )
                            },
                        )
                    }
                    if (expanded) {
                        items(albums, key = { it.key }, contentType = { "cached_album" }) { item ->
                            CachedAlbumRow(
                                item = item,
                                onDelete = { pendingDelete = item },
                                onDetails = { detailsItem = item },
                                modifier = Modifier.padding(start = Spacing.lg),
                            )
                        }
                    }
                }
            }
        }
    }

    detailsItem?.let { item ->
        CacheAudioDetails(item, load = { viewModel.loadDetails(item) }, onDismiss = { detailsItem = null })
    }

    pendingDelete?.let { item ->
        val album = item.album?.title ?: item.summary.bvid
        val size = formatBytes(context, item.summary.bytes)
        BiliDestructiveConfirmation(
            title = "删除这张专辑的缓存？",
            description = "《$album》已缓存的 ${item.summary.cachedPageCount} 个分 P（$size）会一起删除。",
            confirmLabel = "删除",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                viewModel.delete(item)
            },
        )
    }

    if (showClearConfirm) {
        BiliDestructiveConfirmation(
            title = "清空全部缓存？",
            description = "会删除所有已缓存的专辑音频，包括多 P 专辑的各个分 P。",
            confirmLabel = "清空",
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                viewModel.clearAll()
            },
        )
    }
}

@Composable
private fun CacheSummaryCard(
    count: Int,
    totalBytes: Long,
    isClearing: Boolean,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    BiliGroup {
        BiliGroupHeader(
            icon = Icons.Rounded.Storage,
            title = "已缓存 $count 张专辑",
            subtitle = "占用 ${formatBytes(context, totalBytes)}",
            trailing = {
                TextButton(onClick = onClearAll, enabled = !isClearing) {
                    Text(if (isClearing) "正在清空…" else "清空全部")
                }
            },
        )
    }
}

@Composable
private fun CachedAlbumRow(
    item: CachedItemUi,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = item.summary
    val context = LocalContext.current
    val audioSummary = listOfNotNull(
        summary.bvid.takeIf { item.album == null },
        summary.audioQualityLabel?.takeIf { it.isNotBlank() },
        "${summary.cachedPageCount} 个分 P",
        formatBytes(context, summary.bytes),
    ).joinToString(" · ")
    Column(modifier) {
        BiliGroupItem(
            title = item.album?.title ?: "已删除的专辑",
            subtitle = audioSummary,
            leading = {
                CoverImage(
                    url = item.album?.coverModel(),
                    modifier = Modifier.size(BiliLayout.listCoverSize),
                    cornerRadius = BiliLayout.listCoverCorner,
                )
            },
            trailing = {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除缓存",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = BiliLayout.groupItemHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = "更新于 ${formatDate(summary.updatedAtMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDetails) { Text("音频详情") }
        }
    }
}

@Composable
private fun CacheAudioDetails(
    item: CachedItemUi,
    load: suspend () -> List<CachedPageDetails>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val details by produceState<Result<List<CachedPageDetails>>?>(null, item.key) {
        value = try {
            Result.success(load())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("音频缓存详情") },
        text = {
            val result = details
            val pages = result?.getOrNull().orEmpty()
            when {
                result == null -> Text("正在读取音轨…")
                result.isFailure -> Text("暂时无法读取音轨")
                pages.isEmpty() -> Text("这张专辑的缓存已移除")
                else -> LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(pages, key = { it.audio.cid }, contentType = { "audio_page" }) { page ->
                        val audio = page.audio
                        val label = if (audio.page > 0) "第 ${audio.page} 分 P" else "音轨 ${audio.cid}"
                        val summary = listOfNotNull(
                            audio.audioQualityLabel.takeIf { it.isNotBlank() },
                            page.codec,
                            formatBytes(context, audio.bytes),
                            page.averageKbps?.let { "约 $it kbps" },
                        ).joinToString(" · ")
                        BiliGroupItem(title = label, subtitle = summary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

private fun formatBytes(context: android.content.Context, bytes: Long): String =
    android.text.format.Formatter.formatShortFileSize(context, bytes)

private fun formatDate(epochMs: Long): String =
    if (epochMs <= 0L) "-" else SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(epochMs))
