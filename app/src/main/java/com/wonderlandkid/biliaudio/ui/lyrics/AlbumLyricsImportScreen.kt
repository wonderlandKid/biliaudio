package com.wonderlandkid.biliaudio.ui.lyrics

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wonderlandkid.biliaudio.data.lyrics.readLocalLyricsFile
import com.wonderlandkid.biliaudio.data.lyrics.LocalLyricsFile
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.ui.appViewModel
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.components.LoadingBox
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ImportTrack(val uid: String, val title: String)
private data class FolderLyric(val uri: Uri, val name: String)

private data class DraftLyric(val uri: Uri, val file: LocalLyricsFile)

/** 专辑批量导入与单曲导入共用同一套曲目键；无分曲专辑保留 album:<id>。 */
internal fun albumLyricsImportTracks(
    tracks: List<Track>,
    albumTitle: String,
    albumId: Long,
): List<ImportTrack> = tracks.sortedBy { it.index }
    .map { ImportTrack(it.lyricsOwnKey(), it.title) }
    .ifEmpty { listOf(ImportTrack("album:$albumId", albumTitle)) }

private data class AlbumLyricsImportState(
    val album: String? = null,
    val tracks: List<ImportTrack> = emptyList(),
    val files: List<FolderLyric>? = null,
    val drafts: Map<Int, DraftLyric> = emptyMap(),
    val index: Int = 0,
    val editing: Boolean = false,
    val pickingFolder: Boolean = false,
    val completed: Boolean = false,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val current get() = tracks.getOrNull(index)
    val imported get() = drafts.size
    val skipped get() = tracks.size - imported
}

private class AlbumLyricsImportViewModel(
    private val albumId: Long,
    private val albums: AlbumRepository,
    private val lyrics: LyricsRepository,
    private val context: Context,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AlbumLyricsImportState())
    val state = mutableState.asStateFlow()

    init { retryAlbum() }

    fun retryAlbum() {
        mutableState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val album = albums.getAlbum(albumId)
                val tracks = if (album == null) {
                    emptyList()
                } else {
                    albumLyricsImportTracks(albums.getTracks(albumId), album.title, albumId)
                }
                mutableState.value = AlbumLyricsImportState(album = album?.title, tracks = tracks, loading = false)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update { it.copy(loading = false, error = "暂时无法读取专辑。") }
            }
        }
    }

    fun beginFolderPicker(): Boolean {
        if (state.value.busy || state.value.pickingFolder || state.value.current == null) return false
        mutableState.update { it.copy(pickingFolder = true) }
        return true
    }

    fun finishFolderPicker(uri: Uri?) {
        mutableState.update { it.copy(pickingFolder = false) }
        if (uri != null) selectFolder(uri)
    }

    private fun selectFolder(uri: Uri) = process {
        val files = withContext(Dispatchers.IO) {
            val folder = DocumentFile.fromTreeUri(context, uri)?.takeIf { it.isDirectory && it.canRead() }
                ?: throw IOException("无法读取所选文件夹")
            folder.listFiles().mapNotNull { child ->
                val name = child.name ?: return@mapNotNull null
                if (!child.isFile || name.substringAfterLast('.', "").lowercase() !in extensions) return@mapNotNull null
                FolderLyric(child.uri, name)
            }.sortedWith(compareBy<FolderLyric> {
                it.name.takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { it.name.lowercase() })
        }
        mutableState.update { it.copy(files = files) }
        Diag.log("Lyrics", "album folder ready album=$albumId index=${state.value.index} files=${files.size}")
    }

    fun stageFile(index: Int, file: FolderLyric) {
        val current = state.value
        if (current.index != index || current.current == null || file !in current.files.orEmpty()) return
        if (current.drafts.any { (other, draft) -> other != index && draft.uri == file.uri }) return
        process {
            val read = readLocalLyricsFile(context.contentResolver, file.uri, file.name)
            finishTrack(index, DraftLyric(file.uri, read))
        }
    }

    fun skip(index: Int) {
        val current = state.value
        if (current.busy || current.pickingFolder || current.files == null ||
            current.current == null || current.index != index
        ) return
        finishTrack(index, null)
    }

    private fun finishTrack(index: Int, draft: DraftLyric?) {
        mutableState.update {
            it.copy(
                drafts = if (draft == null) it.drafts - index else it.drafts + (index to draft),
                index = if (it.editing) it.tracks.size else index + 1,
                editing = false,
                error = null,
            )
        }
    }

    fun editTrack(index: Int) {
        val current = state.value
        if (current.busy || current.completed || current.current != null || index !in current.tracks.indices) return
        mutableState.update { it.copy(index = index, editing = true, error = null) }
    }

    fun returnToReview() {
        if (state.value.busy || state.value.pickingFolder) return
        mutableState.update { it.copy(index = it.tracks.size, editing = false, error = null) }
    }

    fun confirm() {
        val current = state.value
        if (current.current != null || current.completed) return
        process {
            lyrics.importLocal(current.drafts.toSortedMap().map { (index, draft) ->
                LocalLyricsImport(current.tracks[index].uid, draft.file.raw, draft.file.name)
            })
            mutableState.update { it.copy(completed = true) }
            Diag.log("Lyrics", "album import confirmed album=$albumId imported=${current.imported}")
        }
    }

    private fun process(block: suspend () -> Unit) {
        if (state.value.busy || state.value.pickingFolder) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Diag.log("Lyrics", "album import failed album=$albumId type=${error.javaClass.simpleName}")
                mutableState.update { it.copy(error = error.message ?: "操作失败，请重试。") }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private companion object {
        val extensions = setOf("lrc", "yrc", "ttml", "xml", "txt")
    }
}

@Composable
internal fun AlbumLyricsImportScreen(albumId: Long, onBack: () -> Unit) {
    val vm: AlbumLyricsImportViewModel = appViewModel {
        AlbumLyricsImportViewModel(albumId, it.albumRepository, it.lyricsRepository, it.appContext)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree(), vm::finishFolderPicker)
    val close: () -> Unit = {
        if (!state.busy && !state.pickingFolder) {
            if (state.editing) vm.returnToReview() else onBack()
        }
    }
    BackHandler(enabled = state.busy || state.pickingFolder || state.editing, onBack = close)

    BiliDetailScaffold(title = "导入专辑歌词", onBack = close) { padding ->
        val current = state.current
        val album = state.album
        val files = state.files
        val body = Modifier.fillMaxSize().padding(padding)
        when {
            state.loading -> LoadingBox(body)
            album == null -> EmptyState(
                title = if (state.error == null) "找不到专辑" else "无法加载专辑",
                description = state.error,
                modifier = body,
                actionLabel = if (state.error == null) "返回" else "重试",
                onAction = if (state.error == null) onBack else vm::retryAlbum,
            )
            state.completed -> EmptyState(
                title = "专辑歌词导入完成",
                description = "$album · 已导入 ${state.imported} 首，跳过 ${state.skipped} 首",
                modifier = body,
                actionLabel = "完成",
                onAction = onBack,
            )
            current == null -> Column(body.padding(horizontal = BiliLayout.pageHorizontal)) {
                Text(
                    "复核歌词 · 已选 ${state.imported} 首，跳过 ${state.skipped} 首",
                    modifier = Modifier.padding(vertical = Spacing.md),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                LazyColumn(Modifier.weight(1f)) {
                    itemsIndexed(state.tracks, key = { index, _ -> index }, contentType = { _, _ -> "track" }) { index, track ->
                        BiliGroupItem(
                            title = "${index + 1}. ${track.title}",
                            subtitle = state.drafts[index]?.file?.name ?: "已跳过 · 点此补选",
                            enabled = !state.busy,
                            onClick = { vm.editTrack(index) },
                        )
                    }
                }
                Button(
                    onClick = vm::confirm,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
                ) { Text(if (state.imported == 0) "确认全部跳过" else "确认导入 ${state.imported} 首") }
            }
            else -> Column(body.padding(horizontal = BiliLayout.pageHorizontal)) {
                val index = state.index
                val canChoose = !state.busy && !state.pickingFolder
                val openFolder = { if (vm.beginFolderPicker()) folder.launch(null) }
                Column(Modifier.padding(vertical = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(album, style = MaterialTheme.typography.labelLarge)
                    Text("第 ${state.index + 1} / ${state.tracks.size} 首", style = MaterialTheme.typography.bodyMedium)
                    Text(current.title, style = MaterialTheme.typography.headlineMedium)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(
                        if (files == null) "选一次歌词文件夹，然后按曲序逐首匹配。"
                        else state.drafts[index]?.let { "已选：${it.file.name}" }
                            ?: "点选文件进行配对，最后确认时统一保存。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (files == null) {
                            Button(onClick = openFolder, enabled = canChoose) { Text("选择文件夹") }
                        } else {
                            OutlinedButton(onClick = openFolder, enabled = canChoose) { Text("更换文件夹") }
                            OutlinedButton(onClick = { vm.skip(index) }, enabled = canChoose) { Text("跳过这首") }
                        }
                    }
                }
                if (files != null) {
                    val used = state.drafts.filterKeys { it != index }.values.mapTo(hashSetOf()) { it.uri }
                    val choices = files.filterNot { it.uri in used }
                    if (choices.isEmpty()) {
                        EmptyState("没有可选歌词文件", "可更换文件夹，或跳过这首。")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = BiliLayout.pageBottom)) {
                            items(choices, key = { it.uri.toString() }, contentType = { "file" }) { file ->
                                BiliGroupItem(title = file.name, enabled = canChoose, onClick = { vm.stageFile(index, file) })
                            }
                        }
                    }
                }
            }
        }
    }
}
