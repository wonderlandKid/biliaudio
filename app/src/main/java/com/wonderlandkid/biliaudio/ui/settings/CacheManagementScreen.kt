package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.wonderlandkid.biliaudio.ui.template.rememberMessageHost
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
import com.wonderlandkid.biliaudio.data.impl.LocalAudioIndex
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

@Composable
fun CacheManagementScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: CacheManagementViewModel = appViewModel { container ->
        CacheManagementViewModel(
            localAudio = LocalAudioIndex(container.appContext),
            cacheRepository = container.audioCacheRepository,
            albumRepository = container.albumRepository,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val upgrade = com.wonderlandkid.biliaudio.ui.rememberAppContainer().cacheUpgrade
    val batchState = upgrade.run.collectAsStateWithLifecycle()
    val batch by remember(batchState) { androidx.compose.runtime.derivedStateOf { batchState.value?.copy(download = null, conversion = null) } }
    var showUpgrade by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(batch?.result) { if (batch?.result != null) viewModel.reload() }
    if (showUpgrade) UpgradeSheet(upgrade, batchState) { showUpgrade = false }
    val snackbarHostState = rememberMessageHost(state.message, viewModel::consumeMessage)
    var expandedArtists by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val artists = remember(state.cached, state.local) {
        val groups = (state.cached + state.local.orEmpty()).groupBy { it.album?.artist.orEmpty().normalizedArtistName() }
        LetterIndex.sections(groups.entries.toList()) { it.key }.flatMap { it.items }
            .sortedBy { it.key == UNKNOWN_ARTIST }
    }
    var detailsItem by remember { mutableStateOf<CachedItemUi?>(null) }
    var pendingDelete by remember { mutableStateOf<CachedItemUi?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current

    BiliDetailScaffold(
        onBack = onBack,
        title = "缓存管理",
        actions = {
            if (state.cached.isNotEmpty() || batch != null) {
                TextButton(onClick = { showUpgrade = true }, enabled = !state.isClearing) {
                    Text(when {
                        batch == null -> "批量升级"
                        batch?.result != null -> "升级结果"
                        else -> "升级中 ${batch?.done}/${batch?.total}"
                    })
                }
            }
        },
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) { innerPadding ->
        val body = Modifier.fillMaxSize().padding(innerPadding)
        when {
            state.isLoading -> LoadingBox(body)

            state.loadFailed && artists.isEmpty() -> EmptyState(
                title = "无法读取音频信息",
                modifier = body,
                actionLabel = "重试",
                onAction = viewModel::reload,
            )

            artists.isEmpty() && state.local != null -> EmptyState(
                title = "暂无缓存或本地专辑",
                description = "可以在专辑详情中缓存音频，或从音乐库导入本地专辑。",
                modifier = body,
                actionLabel = "返回",
                onAction = onBack,
            )

            else -> LazyColumn(
                modifier = body,
                contentPadding = BiliLayout.listContentPadding,
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                item(key = "summary", contentType = "storage_summary") {
                    CacheSummaryCard(
                        state = state,
                        onClearAll = { showClearConfirm = true },
                        upgrading = batch != null && batch?.result == null,
                    )
                }
                artists.forEach { (artist, albums) ->
                    val expanded = artist in expandedArtists
                    item(key = "artist:$artist", contentType = "cache_artist") {
                        BiliFolderRow(
                            title = artist,
                            subtitle = "${albums.size} 张专辑 · ${storageSize(context, albums.sumOf { it.bytes }, albums.sumOf { it.unknown })}",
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
                        items(albums, key = { it.key }, contentType = { it::class }) { item ->
                            val indent = Modifier.padding(start = Spacing.lg)
                            when (item) {
                                is CachedItemUi -> CachedAlbumRow(
                                    item = item,
                                    onDelete = { pendingDelete = item },
                                    onDetails = { detailsItem = item },
                                    modifier = indent,
                                )
                                is LocalItemUi -> BiliGroupItem(
                                    title = item.album.title,
                                    subtitle = "本地 · ${item.tracks} 首 · ${storageSize(context, item.bytes, item.unknown)}",
                                    leading = { StorageCover(item) },
                                    modifier = indent,
                                )
                            }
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
            description = "将删除 ${formatBytes(context, state.cached.sumOf { it.bytes })} 离线缓存。本地导入的音频文件会保留。",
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
private fun CacheSummaryCard(state: CacheManagementUiState, onClearAll: () -> Unit, upgrading: Boolean) {
    val context = LocalContext.current
    val cached = state.cached.sumOf { it.bytes }
    val local = state.local.orEmpty().sumOf { it.bytes }
    val unknown = state.local.orEmpty().sumOf { it.unknown }
    val title = when {
        state.local != null -> "音频合计 ${storageSize(context, cached + local, unknown)}"
        state.loadFailed -> "本地统计失败"
        else -> "正在统计本地音频…"
    }
    BiliGroup {
        BiliGroupHeader(
            icon = Icons.Rounded.Storage,
            title = title,
            subtitle = buildString {
                append("离线缓存 · ${state.cached.size} 张 · ${formatBytes(context, cached)}")
                state.local?.let {
                    append("\n本地导入 · ${it.size} 张 · ${storageSize(context, local, unknown)}")
                }
                if (unknown > 0) append("\n${unknown} 首大小未知，未计入合计")
            },
            trailing = {
                if (state.cached.isNotEmpty()) {
                    TextButton(onClick = onClearAll, enabled = !state.isClearing && !upgrading) {
                        Text(if (state.isClearing) "正在清空…" else "清空缓存")
                    }
                }
            },
        )
    }
}

private fun storageSize(context: android.content.Context, bytes: Long, unknown: Int): String = when {
    unknown == 0 -> formatBytes(context, bytes)
    bytes == 0L -> "大小未知"
    else -> "≥ ${formatBytes(context, bytes)}"
}

@Composable
private fun StorageCover(item: StorageAlbum) {
    CoverImage(
        url = item.album?.coverModel(),
        modifier = Modifier.size(BiliLayout.listCoverSize),
        cornerRadius = BiliLayout.listCoverCorner,
    )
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
        "缓存",
        summary.bvid.takeIf { item.album == null },
        summary.audioQualityLabel?.takeIf { it.isNotBlank() },
        "${summary.cachedPageCount} 个分 P",
        formatBytes(context, summary.bytes),
    ).joinToString(" · ")
    Column(modifier) {
        BiliGroupItem(
            title = item.album?.title ?: "已删除的专辑",
            subtitle = audioSummary,
            leading = { StorageCover(item) },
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
            modifier = Modifier.fillMaxWidth().padding(start = BiliLayout.groupItemHorizontal + BiliLayout.listCoverSize + Spacing.md, end = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = formatDate(summary.updatedAtMs),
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
