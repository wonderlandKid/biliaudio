package com.wonderlandkid.biliaudio.ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliDestructiveConfirmation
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
    val artist: String,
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
                    artist = album?.artist?.takeIf { it.isNotBlank() } ?: "未知艺术家",
                    index = song?.track?.index ?: 0,
                )
            }.sortedWith(compareBy<ManagedLyric> { it.artist }.thenBy { it.album }.thenBy { it.index }))
        }.onStart { emit(ManagementList(loading = true)) }
            .catch { emit(ManagementList(error = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ManagementList(loading = true))

    fun retry() { attempts.update { it + 1 } }

    fun remove(uid: String) = action("已移除本地歌词") { lyrics.removeLocal(uid) }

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
    var deleting by remember { mutableStateOf<ManagedLyric?>(null) }
    var exportUid by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val uid = exportUid
        exportUid = null
        if (uri != null && uid != null) vm.export(uid, uri)
    }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    BiliDetailScaffold(title = "歌词管理", onBack = onBack, snackbarHostState = snackbar) { padding ->
        val body = Modifier.fillMaxSize().padding(padding)
        val artists = remember(state.entries) { state.entries.groupBy { it.artist } }
        when {
            state.loading -> LoadingBox(body)
            state.error -> EmptyState("无法读取本地歌词", modifier = body, actionLabel = "重试", onAction = vm::retry)
            state.entries.isEmpty() -> EmptyState(
                "还没有本地歌词",
                "可从播放页导入单首歌词，或在专辑详情的更多菜单中批量导入。",
                modifier = body,
            )
            else -> LazyColumn(modifier = body, contentPadding = PaddingValues(bottom = BiliLayout.pageBottom)) {
                artists.forEach { (artist, entries) ->
                    item(key = "artist:$artist") {
                        Text(artist, Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.md),
                            style = MaterialTheme.typography.titleLarge)
                    }
                    entries.groupBy { it.albumId to it.album }.forEach { (album, songs) ->
                        item(key = "album:${songs.first().uid}") {
                            Text(album.second, Modifier.padding(horizontal = BiliLayout.pageHorizontal, vertical = Spacing.sm),
                                style = MaterialTheme.typography.titleMedium)
                        }
                        items(songs, key = { "track:${it.uid}" }) { song ->
                            BiliGroupItem(title = song.title, subtitle = song.fileName, trailing = {
                                TextButton(
                                    enabled = !busy,
                                    onClick = {
                                        exportUid = song.uid
                                        val fileName = song.fileName.replace('/', '_').replace('\\', '_')
                                        export.launch(if ('.' in fileName) fileName else "${fileName.ifBlank { song.title }}.txt")
                                    },
                                ) { Text("导出") }
                                TextButton(enabled = !busy, onClick = { deleting = song }) { Text("移除") }
                            })
                        }
                    }
                }
            }
        }
    }

    deleting?.let { song ->
        BiliDestructiveConfirmation(
            title = "移除本地歌词？",
            description = "《${song.title}》会恢复为自动匹配歌词，原文件保持原样。",
            confirmLabel = "移除",
            onConfirm = {
                deleting = null
                vm.remove(song.uid)
            },
            onDismiss = { deleting = null },
        )
    }
}
