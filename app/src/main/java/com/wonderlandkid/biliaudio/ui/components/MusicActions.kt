package com.wonderlandkid.biliaudio.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.player.*
import com.wonderlandkid.biliaudio.ui.player.QueueCover
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal enum class MusicAction { Pick, Queues, Lists, Create, Rename, Save, Add, New }

@Composable
internal fun MusicActions(song: TrackWithAlbum? = null, album: Album? = null, onDismiss: () -> Unit) {
    val controller = rememberAppContainer().playbackController
    MusicSheet(controller, MusicAction.Pick, song, album, onDismiss = onDismiss)
}

@Composable
internal fun QueueTools(controller: PlaybackController, state: PlaybackState, current: QueueSummary) {
    val sessions by controller.sessions.collectAsStateWithLifecycle()
    var clearing by remember(current.key) { mutableStateOf(false) }
    var open by remember(current.key) { mutableStateOf(false) }
    var action by remember(current.key) { mutableStateOf<MusicAction?>(null) }
    fun select(value: MusicAction) { open = false; action = value }
    Box {
        IconButton({ open = true }) { Icon(Icons.Rounded.MoreVert, "队列工具") }
        DropdownMenu(open, { open = false }) {
            BiliActionMenuItem("添加音乐", Icons.Rounded.Add) { select(MusicAction.Add) }
            BiliActionMenuItem("命名队列", Icons.Rounded.Edit) { select(MusicAction.Rename) }
            BiliActionMenuItem("另存为歌单", Icons.Rounded.Save) { select(MusicAction.Save) }
            BiliActionMenuItem("新建队列", Icons.Rounded.CreateNewFolder) { select(MusicAction.New) }
            BiliActionMenuItem("清除其他播放队列", Icons.Rounded.DeleteOutline,
                enabled = sessions.size > 1, destructive = true) {
                open = false
                clearing = true
            }
        }
    }
    if (clearing) ClearOtherQueues(controller) { clearing = false }
    action?.let { MusicSheet(controller, it, queue = state.queue, onDismiss = { action = null }) }
}

@Composable
internal fun MusicSheet(
    controller: PlaybackController, initial: MusicAction,
    song: TrackWithAlbum? = null, album: Album? = null,
    queue: List<QueueEntry> = emptyList(), onDismiss: () -> Unit,
    selected: List<TrackWithAlbum> = emptyList(), onSuccess: (() -> Unit)? = null,
) {
    val app = rememberAppContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessions by controller.sessions.collectAsStateWithLifecycle()
    val active = sessions.firstOrNull { it.active }
    var page by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(if (initial == MusicAction.Rename) active?.title.orEmpty() else "") }
    fun submit(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val message = block()
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                onDismiss()
                onSuccess?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "操作失败，请重试", Toast.LENGTH_SHORT).show()
            } finally { busy = false }
        }
    }
    suspend fun resolve(track: TrackWithAlbum?, source: Album?): List<TrackWithAlbum> {
        if (selected.isNotEmpty()) return selected
        if (track != null) return listOf(track)
        val record = checkNotNull(source)
        return app.albumRepository.getTracks(record.id).ifEmpty { listOf(record.wholeAlbumTrack()) }
            .map { TrackWithAlbum(it, record) }
    }
    fun enqueue(key: String?, next: Boolean = false, track: TrackWithAlbum? = song, source: Album? = album) = submit {
        val songs = resolve(track, source)
        check(controller.addMusic(key, name.trim(), songs, source != null, next)) { "队列已变化，请重试" }
        if (next) "已安排接下来播放" else "已添加 ${songs.size} 首"
    }
    fun save(id: Long?) = submit {
        val songs: List<TrackWithAlbum>
        val groups: List<String?>
        if (queue.isEmpty()) {
            songs = resolve(song, album)
            val group = if (album != null) newId() else null
            groups = List(songs.size) { group }
        } else {
            val library = app.albumRepository.songs.first().indexWithWholeAlbums(app.albumRepository.albums.first())
            val kept = queue.filter { it.track.uid in library }.distinctBy { it.track.uid }
            songs = kept.map { library.getValue(it.track.uid) }
            groups = kept.map { it.groupId }
        }
        require(songs.isNotEmpty()) { "没有可保存的歌曲" }
        if (id == null) app.playlistRepository.saveGrouped(null, name.trim(), songs, groups)
        else app.playlistRepository.appendGrouped(id, songs, groups)
        "已保存到歌单，重复歌曲自动跳过"
    }
    val title = when (page) {
        MusicAction.Pick -> song?.track?.title ?: album?.title ?: "已选 ${selected.size} 首散曲"
        MusicAction.Queues -> "添加到播放队列"
        MusicAction.Lists -> "添加到歌单"
        MusicAction.Add -> "添加音乐"
        MusicAction.Create, MusicAction.New -> "新建队列"
        MusicAction.Rename -> "命名队列"
        MusicAction.Save -> if (queue.isEmpty()) "新建歌单" else "另存为歌单"
    }
    BiliBottomSheet(onDismiss) {
        Text(title, Modifier.padding(Spacing.lg), style = MaterialTheme.typography.titleLarge, maxLines = 2)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        when (page) {
            MusicAction.Pick -> Column(Modifier.verticalScroll(rememberScrollState())) {
                if (active != null) {
                    BiliNavigationRow(if (album != null) "下一张播放" else "接下来播放", { enqueue(active.key, true) }, leading = optionIcon(Icons.Rounded.SkipNext))
                    BiliNavigationRow("添加到当前队列", { enqueue(active.key) }, subtitle = active.title, leading = optionIcon(Icons.Rounded.Add))
                }
                BiliNavigationRow("选择或新建队列", { page = MusicAction.Queues }, leading = optionIcon(Icons.Rounded.LibraryMusic))
                if (selected.isEmpty()) BiliNavigationRow("添加到歌单", { page = MusicAction.Lists }, leading = optionIcon(Icons.Rounded.BookmarkAdd))
            }
            MusicAction.Queues -> Column(Modifier.verticalScroll(rememberScrollState())) {
                BiliNavigationRow("新建队列", { page = MusicAction.Create }, leading = optionIcon(Icons.Rounded.Add))
                sessions.forEach { item ->
                    BiliNavigationRow(item.title, { enqueue(item.key) }, subtitle = item.entry.track.title,
                        leading = { QueueCover(item.covers, Modifier.size(48.dp)) })
                }
            }
            MusicAction.Lists -> {
                val lists by app.playlistRepository.playlists.collectAsStateWithLifecycle(emptyList())
                BiliNavigationRow("新建歌单", { page = MusicAction.Save }, leading = optionIcon(Icons.Rounded.Add))
                LazyColumn {
                    items(lists, key = { it.id }, contentType = { "playlist" }) {
                        BiliNavigationRow(it.name, { save(it.id) }, detail = "${it.trackCount} 首", leading = optionIcon(Icons.Rounded.LibraryMusic))
                    }
                }
            }
            MusicAction.Add -> {
                val key = if (initial == MusicAction.New) null else active?.key ?: return@BiliBottomSheet
                var query by remember { mutableStateOf("") }
                var whole by remember { mutableStateOf(false) }
                SearchField(query, { query = it }, Modifier.padding(horizontal = Spacing.lg))
                BiliContentTabs(listOf("歌曲", "专辑"), if (whole) 1 else 0, { whole = it == 1 })
                if (whole) {
                    val albums by remember(query) { app.albumRepository.searchAlbums(query) }.collectAsStateWithLifecycle(emptyList())
                    SearchResults(albums, { it.id }) {
                        BiliNavigationRow(it.title, { enqueue(key, source = it) }, subtitle = it.artist, leading = optionIcon(Icons.Rounded.Album))
                    }
                } else {
                    val songs by remember(query) { app.albumRepository.searchSongs(query) }.collectAsStateWithLifecycle(emptyList())
                    SearchResults(songs, { it.track.uid }) {
                        BiliNavigationRow(it.track.title, { enqueue(key, track = it) }, subtitle = "${it.album.artist} · ${it.album.title}", leading = optionIcon(Icons.Rounded.MusicNote))
                    }
                }
            }
            else -> Column(Modifier.padding(horizontal = Spacing.lg)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("名称") })
                if (page == MusicAction.Save) Text("重复歌曲只保留第一首，跳过已失效的歌曲。")
                if (page in listOf(MusicAction.New, MusicAction.Create) && sessions.size >= 10) Text("已满 10 个队列，将替换最久未使用的队列。")
                Button(enabled = !busy && name.isNotBlank(), onClick = {
                    when (page) {
                        MusicAction.New -> page = MusicAction.Add
                        MusicAction.Create -> enqueue(null)
                        MusicAction.Save -> save(null)
                        else -> { active?.let { controller.renameQueue(it.key, name) }; onDismiss() }
                    }
                }) { Text(if (page == MusicAction.New) "选择音乐" else "确定") }
            }
        }
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun <T> SearchResults(results: List<T>, key: (T) -> Any, row: @Composable (T) -> Unit) {
    if (results.isEmpty()) Text("暂无匹配内容", Modifier.padding(Spacing.lg))
    else LazyColumn { items(results, key = key, contentType = { "result" }) { row(it) } }
}

@Composable
internal fun ClearOtherQueues(controller: PlaybackController, dismiss: () -> Unit) {
    val sessions by controller.sessions.collectAsStateWithLifecycle()
    val current = remember { sessions.firstOrNull { it.active } }
    BiliDestructiveConfirmation(
        title = "清除其他播放队列？",
        description = "仅保留当前队列「${current?.title.orEmpty()}」及其进度，其他队列的进度将被删除。原歌单和专辑不受影响。",
        confirmLabel = "清除其他队列",
        onDismiss = dismiss,
        onConfirm = {
            current?.let { controller.clearOtherSessions(it.key) }
            dismiss()
        },
    )
}
