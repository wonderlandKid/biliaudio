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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.coverModel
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
 * 展示设备上已缓存的专辑音频（多 P 专辑按专辑聚合：分 P 数 / 总大小 / 档位 / 更新时间），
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
        when {
            state.isLoading -> LoadingBox(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )

            state.items.isEmpty() -> EmptyState(
                title = "还没有缓存",
                description = "在专辑详情 → 更多菜单里缓存整张专辑音频，离线也能听。",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = BiliLayout.pageHorizontal,
                    end = BiliLayout.pageHorizontal,
                    top = Spacing.sm,
                    bottom = BiliLayout.pageBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "summary") {
                    CacheSummaryCard(
                        count = state.items.size,
                        totalBytes = state.totalBytes,
                        isClearing = state.isClearing,
                        onClearAll = { showClearConfirm = true },
                    )
                }
                items(
                    items = state.items,
                    key = { item -> item.key },
                    contentType = { "cached_album" },
                ) { item ->
                    CacheAlbumCard(
                        item = item,
                        onDelete = { pendingDelete = item },
                        onDetails = { detailsItem = item },
                    )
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
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Rounded.Storage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "已缓存 $count 张专辑", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "占用 ${formatBytes(context, totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onClearAll, enabled = !isClearing) {
                Text(if (isClearing) "正在清空…" else "清空全部")
            }
        }
    }
}

@Composable
private fun CacheAlbumCard(
    item: CachedItemUi,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
) {
    val summary = item.summary
    val context = LocalContext.current
    BiliGroup(contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = item.album?.title ?: "已删除的专辑",
            subtitle = item.album?.artist ?: summary.bvid,
            leading = {
                CoverImage(
                    url = item.album?.coverModel(),
                    modifier = Modifier.size(56.dp),
                    cornerRadius = 14.dp,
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            CacheChip(
                buildString {
                    append("音频")
                    summary.audioQualityLabel?.takeIf { it.isNotBlank() }?.let { append(" $it") }
                    append(" · ${formatBytes(context = context, bytes = summary.bytes)}")
                },
            )
            CacheChip("${summary.cachedPageCount} 个分 P")
            TextButton(onClick = onDetails) { Text("音频详情") }
            Text(
                text = "更新于 ${formatDate(summary.updatedAtMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
            )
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

@Composable
private fun CacheChip(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        )
    }
}

private fun formatBytes(context: android.content.Context, bytes: Long): String =
    android.text.format.Formatter.formatShortFileSize(context, bytes)

private fun formatDate(epochMs: Long): String =
    if (epochMs <= 0L) "-" else SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(epochMs))
