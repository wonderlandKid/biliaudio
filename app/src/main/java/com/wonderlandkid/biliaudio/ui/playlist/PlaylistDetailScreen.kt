package com.wonderlandkid.biliaudio.ui.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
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
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliBottomSheet
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.CoverImage
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.components.LoudnessMenuItem
import com.wonderlandkid.biliaudio.ui.components.ClearOtherQueues
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.components.SongSelection
import com.wonderlandkid.biliaudio.ui.components.SongRow
import com.wonderlandkid.biliaudio.ui.player.groupedTracks
import com.wonderlandkid.biliaudio.ui.components.SearchField
import com.wonderlandkid.biliaudio.ui.components.coverModel
import com.wonderlandkid.biliaudio.ui.player.EditableTracks
import com.wonderlandkid.biliaudio.ui.player.toBlocks
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.template.rememberMessageHost
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.TimeUtils

private enum class PlaylistPopup { Menu, Loudness, Rename, Delete, Add, Clear }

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
    var popup by remember(playlistId) { mutableStateOf<PlaylistPopup?>(null) }
    fun dismiss() { popup = null }
    var draft by remember(playlistId) { mutableStateOf<List<QueueEntry>?>(null) }
    val editing = draft != null
    fun cancelEdit() { if (!state.isSaving) draft = null }
    val selection = remember(playlistId) { SongSelection() }
    val controller = rememberAppContainer().playbackController

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    BackHandler(enabled = editing) { cancelEdit() }
    BiliDetailScaffold(
        onBack = { if (editing) cancelEdit() else onBack() },
        title = if (editing) "编辑歌单" else "歌单",
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        actions = {
            if (editing) {
                TextButton(
                    onClick = ::cancelEdit,
                    enabled = !state.isSaving,
                ) { Text("取消") }
                TextButton(
                    onClick = { draft?.let { viewModel.saveEdited(it) { draft = null } } },
                    enabled = !state.isSaving && state.playlist != null,
                ) { Text(if (state.isSaving) "保存中…" else "保存") }
            } else if (state.playlist != null) {
                IconButton(
                    onClick = { selection.clear(); draft = state.playlist?.let(::playlistQueueEntries) },
                    enabled = state.playlist?.tracks?.isNotEmpty() == true,
                ) {
                    Icon(Icons.Rounded.Reorder, contentDescription = "编辑歌曲")
                }
                IconButton(onClick = { popup = PlaylistPopup.Menu }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                }
                DropdownMenu(expanded = popup == PlaylistPopup.Menu, onDismissRequest = ::dismiss) {
                    LoudnessMenuItem { popup = PlaylistPopup.Loudness }
                    BiliActionMenuItem("重命名", Icons.Rounded.Edit) { popup = PlaylistPopup.Rename }
                    val sessions by controller.sessions.collectAsStateWithLifecycle()
                    BiliActionMenuItem("清除其他播放队列", Icons.Rounded.DeleteOutline,
                        enabled = sessions.size > 1 && sessions.any { it.active }) { popup = PlaylistPopup.Clear }
                    BiliActionMenuItem("删除歌单", Icons.Rounded.DeleteOutline, destructive = true) {
                        popup = PlaylistPopup.Delete
                    }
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
                entries = draft.orEmpty(),
                currentIndex = draft.orEmpty().indexOfFirst { it.track.id == state.currentTrackId },
                isPlaying = state.isPlaying,
                onChange = { if (!state.isSaving) draft = it },
                modifier = bodyModifier,
            )

            else -> PlaylistContentList(
                playlist = playlist,
                currentTrackId = state.currentTrackId,
                isPlaying = state.isPlaying,
                onPlayAll = viewModel::playAll,
                onAddSongs = { popup = PlaylistPopup.Add },
                onPlay = viewModel::playAt,
                onRemove = viewModel::removeSong,
                selection = selection,
                modifier = bodyModifier,
            )
        }
    }

    if (popup == PlaylistPopup.Clear) ClearOtherQueues(controller, ::dismiss)
    if (popup == PlaylistPopup.Loudness) {
        com.wonderlandkid.biliaudio.ui.settings.LoudnessOverride("playlist:$playlistId", ::dismiss)
    }
    if (popup == PlaylistPopup.Add) {
        AddSongsSheet(
            songs = state.allSongs,
            existingUids = state.playlist?.tracks?.map { it.track.uid }?.toSet().orEmpty(),
            onDismiss = ::dismiss,
            onConfirm = { selected ->
                dismiss()
                viewModel.addSongs(selected)
            },
        )
    }

    if (popup == PlaylistPopup.Rename) {
        var renameText by remember { mutableStateOf(state.playlist?.playlist?.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = ::dismiss,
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
                        dismiss()
                        viewModel.renamePlaylist(renameText)
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { dismiss() }) { Text("取消") }
            },
        )
    }

    if (popup == PlaylistPopup.Delete && !state.deleted) {
        BiliDestructiveConfirmation(
            title = "删除歌单？",
            description = "音乐库里的歌曲会保留。",
            confirmLabel = "删除",
            busyLabel = "正在删除…",
            busy = state.isDeleting,
            error = state.deleteError,
            onConfirm = viewModel::deletePlaylist,
            onDismiss = {
                dismiss()
                viewModel.dismissDeleteError()
            },
        )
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
    selection: SongSelection,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(playlist.tracks, playlist.groupIds) {
        playlistQueueEntries(playlist).toBlocks()
    }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    Column(modifier) {
        selection.Toolbar()
        LazyColumn(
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
                groupedTracks(blocks, expanded) { index, _ ->
                    val song = playlist.tracks[index]
                    SongRow(
                        song = song,
                        onClick = { if (selection.active) selection.toggle(song) else onPlay(index) },
                        onLongClick = { selection.toggle(song) },
                        selected = selection.checked(song.track.uid),
                        isCurrent = song.track.id == currentTrackId,
                        isPlaying = isPlaying,
                        trailing = {
                            Text(TimeUtils.formatDuration(song.track.durationMs),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (playlist.groupIds.getOrNull(index).isNullOrBlank()) IconButton(onClick = { onRemove(song.track.uid) }) {
                                Icon(Icons.Rounded.RemoveCircleOutline, "从歌单移除")
                            }
                        },
                    )
                }
            }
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
                .padding(top = Spacing.lg)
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
                items(filtered, key = { it.track.uid }, contentType = { "candidate" }) { song ->
                    val uid = song.track.uid
                    val already = uid in existingUids
                    BiliGroupItem(
                        title = song.track.title,
                        subtitle = if (already) "已在歌单中" else "${song.album.artist} · ${song.album.title}",
                        enabled = !already,
                        onClick = { selected = if (uid in selected) selected - uid else selected + uid },
                        leading = {
                            Checkbox(checked = already || uid in selected, onCheckedChange = null, enabled = !already)
                            CoverImage(song.coverModel(), Modifier.size(40.dp), cornerRadius = BiliLayout.listCoverCorner)
                        },
                    )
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
