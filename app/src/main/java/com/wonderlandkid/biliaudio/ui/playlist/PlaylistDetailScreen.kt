package com.wonderlandkid.biliaudio.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.PlaylistWithTracks
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.player.PlaybackMapping
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliActionMenuItem
import com.wonderlandkid.biliaudio.ui.components.BiliBottomSheet
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.LoudnessMenuItem
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import com.wonderlandkid.biliaudio.ui.components.PlayingIndicator
import com.wonderlandkid.biliaudio.ui.components.SearchField
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.player.EditableTracks
import com.wonderlandkid.biliaudio.ui.player.toBlocks
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.template.rememberMessageHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: PlaylistDetailViewModel = appViewModel { container ->
        PlaylistDetailViewModel(
            playlistId = playlistId,
            playlistRepository = container.playlistRepository,
            albumRepository = container.albumRepository,
            playbackController = container.playbackController,
        )
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = rememberMessageHost(state.message, viewModel::consumeMessage)
    var menuExpanded by remember { mutableStateOf(false) }
    var showLoudness by remember { mutableStateOf(false) }
    if (showLoudness) com.wonderlandkid.biliaudio.ui.settings.LoudnessOverride("playlist:$playlistId") { showLoudness = false }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var draftEntries by remember { mutableStateOf(emptyList<QueueEntry>()) }
    var actionSong by remember { mutableStateOf<TrackWithAlbum?>(null) }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    val startEditing: () -> Unit = {
        val playlist = state.playlist
        if (playlist != null) {
            draftEntries = playlistQueueEntries(playlist)
            actionSong = null
            menuExpanded = false
            editing = true
        }
    }
    val finishEditing: () -> Unit = {
        val playlist = state.playlist
        if (playlist == null) {
            editing = false
        } else {
            val songsByUid = playlist.tracks.associateBy { it.track.uid }
            val songs = mutableListOf<TrackWithAlbum>()
            val groupIds = mutableListOf<String?>()
            draftEntries.forEach { entry ->
                songsByUid[entry.track.uid]?.let { song ->
                    songs += song
                    groupIds += entry.groupId
                }
            }
            viewModel.saveEdited(songs, groupIds) { editing = false }
        }
    }
    BackHandler(enabled = editing) {
        if (!state.isSaving) editing = false
    }

    BiliDetailScaffold(
        onBack = {
            if (editing) {
                if (!state.isSaving) editing = false
            } else {
                onBack()
            }
        },
        title = if (editing) "编辑歌单" else "歌单",
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        actions = {
            if (editing) {
                TextButton(
                    onClick = { editing = false },
                    enabled = !state.isSaving,
                ) { Text("取消") }
                TextButton(
                    onClick = finishEditing,
                    enabled = !state.isSaving && state.playlist != null,
                ) { Text(if (state.isSaving) "保存中…" else "保存") }
            } else if (state.playlist != null) {
                IconButton(
                    onClick = startEditing,
                    enabled = state.playlist?.tracks?.isNotEmpty() == true,
                ) {
                    Icon(Icons.Rounded.Reorder, contentDescription = "编辑歌曲")
                }
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    LoudnessMenuItem {
                        menuExpanded = false
                        showLoudness = true
                    }
                    BiliActionMenuItem(
                        label = "重命名",
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            menuExpanded = false
                            renameText = state.playlist?.playlist?.name.orEmpty()
                            showRenameDialog = true
                        },
                    )
                    BiliActionMenuItem(
                        label = "删除歌单",
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        onClick = {
                            menuExpanded = false
                            showDeleteDialog = true
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        val playlist = state.playlist
        val bodyModifier = Modifier.fillMaxSize().padding(innerPadding)
        when {
            state.isLoading -> LoadingBox(modifier = bodyModifier)
            state.loadError != null -> EmptyState(
                title = "加载失败",
                description = state.loadError,
                modifier = bodyModifier,
                actionLabel = "重试",
                onAction = viewModel::retry,
            )
            playlist == null -> EmptyState(
                title = "找不到歌单",
                description = "这份歌单可能已被删除。",
                modifier = bodyModifier,
                actionLabel = "返回",
                onAction = onBack,
            )

            editing -> EditableTracks(
                entries = draftEntries,
                onChange = { draftEntries = it },
                modifier = bodyModifier,
            )

            else -> PlaylistContentList(
                playlist = playlist,
                currentTrackId = state.currentTrackId,
                isPlaying = state.isPlaying,
                onPlayAll = viewModel::playAll,
                onAddSongs = { showAddSheet = true },
                onPlay = viewModel::playAt,
                onRemove = viewModel::removeSong,
                onLongPress = { actionSong = it },
                modifier = bodyModifier,
            )
        }
    }

    if (showAddSheet) {
        AddSongsSheet(
            songs = state.allSongs,
            existingUids = state.playlist?.tracks?.map { it.track.uid }?.toSet().orEmpty(),
            onDismiss = { showAddSheet = false },
            onConfirm = { selected ->
                showAddSheet = false
                viewModel.addSongs(selected)
            },
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("重命名歌单") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("歌单名") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRenameDialog = false
                        viewModel.renamePlaylist(renameText)
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("取消") }
            },
        )
    }

    if (showDeleteDialog && !state.deleted) {
        BiliDestructiveConfirmation(
            title = "删除歌单？",
            description = "音乐库里的歌曲会保留。",
            confirmLabel = "删除",
            busyLabel = "正在删除…",
            busy = state.isDeleting,
            error = state.deleteError,
            onConfirm = viewModel::deletePlaylist,
            onDismiss = {
                showDeleteDialog = false
                viewModel.dismissDeleteError()
            },
        )
    }

    actionSong?.let { song ->
        MusicActions(song = song, onDismiss = { actionSong = null })
    }
}

@Composable
private fun PlaylistContentList(
    playlist: PlaylistWithTracks,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayAll: () -> Unit,
    onAddSongs: () -> Unit,
    onPlay: (Int) -> Unit,
    onRemove: (String) -> Unit,
    onLongPress: (TrackWithAlbum) -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(playlist.tracks, playlist.groupIds) {
        playlistQueueEntries(playlist).toBlocks()
    }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = BiliLayout.pageBottom),
    ) {
        item(key = "header", contentType = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                Text(
                    text = playlist.playlist.name,
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.tracks.size} 首歌曲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(Spacing.sm))
                Row(
                    modifier = Modifier.padding(top = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Button(
                        onClick = onPlayAll,
                        enabled = playlist.tracks.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(Spacing.xs))
                        Text("播放全部")
                    }
                    OutlinedButton(onClick = onAddSongs) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(Spacing.xs))
                        Text("添加歌曲")
                    }
                }
            }
        }
        if (playlist.tracks.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyState(
                    title = "歌单还是空的",
                    description = "从音乐库里添加喜欢的歌曲。",
                    actionLabel = "添加歌曲",
                    onAction = onAddSongs,
                )
            }
        } else {
            blocks.forEachIndexed { blockIndex, block ->
                val groupId = block.groupId
                if (groupId != null) {
                    val isCollapsed = collapsedGroups[groupId] == true
                    val album = block.entries.first()
                    item(key = "group:$blockIndex", contentType = "groupHeader") {
                        PlaylistGroupHeader(
                            album = album,
                            title = album.albumTitle,
                            subtitle = "${album.artist} · ${block.entries.size} 首",
                            collapsed = isCollapsed,
                            onToggle = {
                                collapsedGroups[groupId] = !isCollapsed
                            },
                        )
                    }
                    if (isCollapsed) return@forEachIndexed
                }
                block.entries.forEachIndexed { offset, entry ->
                    val index = block.start + offset
                    val song = playlist.tracks[index]
                    item(
                        key = "track:${song.track.uid}",
                        contentType = "playlistTrack",
                    ) {
                        PlaylistTrackRow(
                            song = song,
                            onClick = { onPlay(index) },
                            onLongClick = { onLongPress(song) },
                            onRemove = { onRemove(song.track.uid) },
                            isCurrent = song.track.id == currentTrackId,
                            isPlaying = isPlaying,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGroupHeader(
    album: QueueEntry,
    title: String,
    subtitle: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        CoverImage(
            url = album.coverModel(),
            modifier = Modifier.size(40.dp),
            cornerRadius = BiliLayout.listCoverCorner,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            contentDescription = if (collapsed) "展开分组" else "收起分组",
        )
    }
}

@Composable
private fun PlaylistTrackRow(
    song: TrackWithAlbum,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    isCurrent: Boolean,
    isPlaying: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = "播放曲目",
                onLongClickLabel = "歌曲操作",
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = BiliLayout.groupItemVertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = song.coverModel(),
                modifier = Modifier.size(BiliLayout.listCoverSize),
                cornerRadius = BiliLayout.listCoverCorner,
            )
            if (isCurrent) PlayingIndicator(isPlaying)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.album.artist + " · " + song.album.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = TimeUtils.formatDuration(song.track.durationMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.RemoveCircleOutline,
                contentDescription = "从歌单移除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun playlistQueueEntries(playlist: PlaylistWithTracks): List<QueueEntry> =
    PlaybackMapping.buildQueueEntries(playlist.tracks).mapIndexed { index, entry ->
        entry.copy(groupId = playlist.groupIds.getOrNull(index)?.takeIf { it.isNotBlank() })
    }

/** 确认添加时按完整候选过滤，避免搜索过滤隐藏已选项并保持候选顺序。 */
internal fun selectedSongsInOrder(
    candidates: List<TrackWithAlbum>,
    selectedUids: Set<String>,
): List<TrackWithAlbum> = candidates.filter { it.track.uid in selectedUids }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSongsSheet(
    songs: List<TrackWithAlbum>,
    existingUids: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<TrackWithAlbum>) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    // 避免从“新建歌单”对话框带过来的键盘挡住歌曲列表。
    LaunchedEffect(Unit) { focusManager.clearFocus() }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val filtered = remember(songs, query) {
        val q = query.trim()
        if (q.isEmpty()) songs else songs.filter {
            it.track.title.contains(q, ignoreCase = true) ||
                it.album.title.contains(q, ignoreCase = true) ||
                it.album.artist.contains(q, ignoreCase = true)
        }
    }
    BiliBottomSheet(onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(top = Spacing.md)
                .padding(horizontal = Spacing.lg),
        ) {
            Text(text = "添加歌曲", style = MaterialTheme.typography.titleLarge)
            SearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "搜索歌曲、专辑、艺术家",
                modifier = Modifier.padding(vertical = Spacing.sm),
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = Spacing.md),
            ) {
                items(filtered, key = { it.track.uid }) { song ->
                    val already = song.track.uid in existingUids
                    val checked = song.track.uid in selected || already
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !already) {
                                selected = if (song.track.uid in selected) {
                                    selected - song.track.uid
                                } else {
                                    selected + song.track.uid
                                }
                            }
                            .padding(vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            enabled = !already,
                        )
                        CoverImage(
                            url = song.coverModel(),
                            modifier = Modifier.size(40.dp),
                            cornerRadius = 10.dp,
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = Spacing.sm),
                        ) {
                            Text(
                                text = song.track.title,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (already) "已在歌单中" else "${song.album.artist} · ${song.album.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Button(
                onClick = {
                    onConfirm(selectedSongsInOrder(songs, selected))
                },
                enabled = selected.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.md),
            ) {
                Text("添加 ${selected.size} 首")
            }
        }
    }
}
