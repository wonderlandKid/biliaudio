package com.wonderlandkid.biliaudio.ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ManagedLyric(
    val uid: String,
    val fileName: String,
    val title: String,
    val albumId: Long?,
    val album: String,
    val artist: String?,
    val index: Int,
)

private data class ManagementList(val entries: List<ManagedLyric> = emptyList(), val loading: Boolean = false, val error: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
private class LyricsManagementViewModel(
    albums: AlbumRepository,
    private val lyrics: LyricsRepository,
    private val context: Context,
) : ViewModel() {
    private val attempts = MutableStateFlow(0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy

    val state = attempts.flatMapLatest {
        combine(lyrics.localLyrics, albums.songs, albums.albums) { entries, songs, albumList ->
            val byTrack = songs.associateBy { it.track.uid }
            val byAlbumId = albumList.associateBy { it.id }
            ManagementList(entries = entries.map { entry ->
                val song = byTrack[entry.trackUid]
                val album = song?.album ?: entry.trackUid.takeIf { it.startsWith("album:") }
                    ?.substringAfter(':')?.toLongOrNull()?.let(byAlbumId::get)
                ManagedLyric(
                    uid = entry.trackUid,
                    fileName = entry.sourceName,
                    title = song?.track?.title ?: album?.title ?: entry.sourceName,
                    albumId = album?.id,
                    album = album?.title ?: "未关联专辑",
                    artist = album?.artist?.takeIf { it.isNotBlank() },
                    index = song?.track?.index ?: 0,
                )
            }.sortedWith(compareBy<ManagedLyric> { it.artist }.thenBy { it.album }.thenBy { it.index }))
        }.onStart { emit(ManagementList(loading = true)) }
            .catch { emit(ManagementList(error = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ManagementList(loading = true))

    fun retry() { attempts.update { it + 1 } }

    fun remove(uid: String) = action("已移除本地歌词") { lyrics.removeLocal(uid) }

    fun removeBatch(uids: Set<String>) = action("已批量移除本地歌词") {
        lyrics.removeLocalBatch(uids)
    }

    fun export(uid: String, uri: Uri) = action("已导出歌词文件") {
        val stored = lyrics.getStored(uid)?.takeIf { it.sourceType == LyricSourceType.LOCAL_FILE }
            ?: throw IOException("该本地歌词已被替换或移除")
        withContext(Dispatchers.IO) {
            val file = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("无法写入目标文件")
            file.bufferedWriter(Charsets.UTF_8).use { it.write(stored.rawLyrics) }
        }
    }

    private fun action(success: String, block: suspend () -> Unit) {
        if (mutableBusy.value) return
        mutableBusy.value = true
        viewModelScope.launch {
            try {
                block()
                messages.emit(success)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                messages.emit(error.message ?: "操作失败，请重试。")
            } finally {
                mutableBusy.value = false
            }
        }
    }
}

@Composable
internal fun LyricsManagementScreen(onBack: () -> Unit) {
    val vm: LyricsManagementViewModel = appViewModel {
        LyricsManagementViewModel(it.albumRepository, it.lyricsRepository, it.appContext)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var batchPending by remember { mutableStateOf<Set<String>?>(null) }
    var deleting by remember { mutableStateOf<ManagedLyric?>(null) }
    var exportUid by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedArtists by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var expandedAlbums by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val uid = exportUid
        exportUid = null
        if (uri != null && uid != null) vm.export(uid, uri)
    }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    BiliDetailScaffold(
        title = if (selecting) "已选 ${selected.size} 首" else "歌词管理",
        onBack = {
            if (selecting) {
                selecting = false
                selected = arrayListOf()
            } else onBack()
        },
        snackbarHostState = snackbar,
        actions = {
            if (state.entries.isNotEmpty() && !busy) {
                if (selecting) {
                    TextButton(onClick = { selected = ArrayList(state.entries.map { it.uid }) }) { Text("全选") }
                    TextButton(
                        onClick = { batchPending = selected.toSet() },
                        enabled = selected.isNotEmpty(),
                    ) { Text("移除") }
                } else {
                    TextButton(onClick = { selecting = true }) { Text("批量管理") }
                }
            }
        },
    ) { padding ->
        val body = Modifier.fillMaxSize().padding(padding)
        val artists = remember(state.entries) {
            state.entries.groupBy { it.artist }.mapValues { (_, entries) -> entries.groupBy { it.albumId } }
        }
        when {
            state.loading -> LoadingBox(body)
            state.error -> EmptyState("无法读取本地歌词", modifier = body, actionLabel = "重试", onAction = vm::retry)
            state.entries.isEmpty() -> EmptyState(
                "还没有本地歌词",
                "可从播放页导入单首歌词，或在专辑详情的更多菜单中批量导入。",
                modifier = body,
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
                artists.forEach { (artist, albums) ->
                    val artistKey = if (artist == null) "artist:unknown" else "artist:name:$artist"
                    val artistExpanded = artistKey in expandedArtists
                    item(key = artistKey, contentType = "artist") {
                        LyricsFolderRow(
                            title = artist ?: "未知艺术家",
                            subtitle = "${albums.size} 张专辑 · ${albums.values.sumOf { it.size }} 首歌词",
                            icon = Icons.Rounded.Person,
                            expanded = artistExpanded,
                            onClick = { expandedArtists = expandedArtists.toggled(artistKey) },
                        )
                    }
                    if (artistExpanded) {
                        albums.forEach { (albumId, songs) ->
                            val albumKey = albumId?.let { "album:$it" } ?: "album:unlinked:$artistKey"
                            val albumExpanded = albumKey in expandedAlbums
                            item(key = albumKey, contentType = "album") {
                                LyricsFolderRow(
                                    title = songs.first().album,
                                    subtitle = "${songs.size} 首歌词",
                                    icon = Icons.Rounded.Album,
                                    expanded = albumExpanded,
                                    modifier = Modifier.padding(start = Spacing.lg),
                                    onClick = { expandedAlbums = expandedAlbums.toggled(albumKey) },
                                )
                            }
                            if (albumExpanded) {
                                items(songs, key = { "track:${it.uid}" }, contentType = { "lyric" }) { song ->
                                    ManagedLyricRow(
                                        song = song,
                                        busy = busy,
                                        onExport = {
                                            exportUid = song.uid
                                            val fileName = song.fileName.replace('/', '_').replace('\\', '_')
                                            export.launch(if ('.' in fileName) fileName else "${fileName.ifBlank { song.title }}.txt")
                                        },
                                        onRemove = { deleting = song },
                                        isSelected = if (selecting) song.uid in selected else null,
                                        onToggle = { selected = selected.toggled(song.uid) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    batchPending?.let { tracks ->
        BiliDestructiveConfirmation(
            title = "移除 ${tracks.size} 首本地歌词？",
            description = "将移除应用内的歌词副本，对应曲目可重新匹配在线歌词。",
            confirmLabel = "批量移除",
            onConfirm = {
                batchPending = null
                selecting = false
                selected = arrayListOf()
                vm.removeBatch(tracks)
            },
            onDismiss = { batchPending = null },
        )
    }

    deleting?.let { song ->
        BiliDestructiveConfirmation(
            title = "移除本地歌词？",
            description = "移除《${song.title}》的应用内副本后，将重新匹配在线歌词。",
            confirmLabel = "移除",
            onConfirm = {
                deleting = null
                vm.remove(song.uid)
            },
            onDismiss = { deleting = null },
        )
    }
}


private fun List<String>.toggled(key: String): ArrayList<String> =
    ArrayList(this).apply { if (!remove(key)) add(key) }

@Composable
private fun LyricsFolderRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BiliGroup(modifier = modifier, contentPadding = PaddingValues(0.dp)) {
        BiliGroupItem(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.semantics { stateDescription = if (expanded) "已展开" else "已收拢" },
            onClick = onClick,
            leading = {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
            trailing = {
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

@Composable
private fun ManagedLyricRow(
    song: ManagedLyric,
    busy: Boolean,
    onExport: () -> Unit,
    onRemove: () -> Unit,
    isSelected: Boolean?,
    onToggle: () -> Unit,
) {
    var showActions by remember { mutableStateOf(false) }
    BiliGroupItem(
        title = song.title,
        subtitle = song.fileName,
        modifier = Modifier.padding(start = Spacing.xxl),
        onClick = if (isSelected != null) onToggle else null,
        trailing = {
            if (isSelected != null) {
                Checkbox(checked = isSelected, onCheckedChange = null)
            } else Box {
                IconButton(onClick = { showActions = true }, enabled = !busy) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "管理${song.title}的歌词")
                }
                DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                    DropdownMenuItem(
                        text = { Text("导出歌词") },
                        onClick = {
                            showActions = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("移除歌词") },
                        onClick = {
                            showActions = false
                            onRemove()
                        },
                    )
                }
            }
        },
    )
}
