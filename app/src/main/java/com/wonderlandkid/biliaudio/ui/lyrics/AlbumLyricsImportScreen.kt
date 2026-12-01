package com.wonderlandkid.biliaudio.ui.lyrics

import android.content.Context
import android.net.Uri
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
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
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

private data class ImportTrack(val uid: String, val title: String)
private data class FolderLyric(val uri: Uri, val name: String)

private data class AlbumLyricsImportState(
    val album: String? = null,
    val tracks: List<ImportTrack> = emptyList(),
    val files: List<FolderLyric>? = null,
    val usedFiles: Set<Uri> = emptySet(),
    val index: Int = 0,
    val imported: Int = 0,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val current get() = tracks.getOrNull(index)
    val skipped get() = index - imported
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
                val tracks = if (album == null) emptyList() else albums.getTracks(albumId).sortedBy { it.index }
                    .map { ImportTrack(it.uid.ifBlank { "album:$albumId" }, it.title) }
                    .ifEmpty { listOf(ImportTrack("album:$albumId", album.title)) }
                mutableState.value = AlbumLyricsImportState(album = album?.title, tracks = tracks, loading = false)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update { it.copy(loading = false, error = "暂时无法读取专辑。") }
            }
        }
    }

    fun selectFolder(uri: Uri) = process {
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
    }

    fun importFile(file: FolderLyric) {
        val track = state.value.current ?: return
        if (file.uri in state.value.usedFiles) return
        process {
            val read = readLocalLyricsFile(context.contentResolver, file.uri, file.name)
            val previous = lyrics.getStored(track.uid)
            lyrics.save(track.uid, read.raw, LyricSourceType.LOCAL_FILE, read.name, previous?.delayMs ?: 0L, isManual = true)
            mutableState.update {
                it.copy(index = it.index + 1, imported = it.imported + 1, usedFiles = it.usedFiles + file.uri)
            }
            Diag.log("Lyrics", "album import album=$albumId imported=${state.value.imported}")
        }
    }

    fun skip() {
        if (!state.value.busy && state.value.files != null && state.value.current != null) {
            mutableState.update { it.copy(index = it.index + 1, error = null) }
        }
    }

    private fun process(block: suspend () -> Unit) {
        if (state.value.busy) return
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
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) vm.selectFolder(it)
    }

    BiliDetailScaffold(title = "导入专辑歌词", onBack = onBack) { padding ->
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
            current == null -> EmptyState(
                title = "专辑歌词导入完成",
                description = "$album · 已导入 ${state.imported} 首，跳过 ${state.skipped} 首",
                modifier = body,
                actionLabel = "完成",
                onAction = onBack,
            )
            else -> Column(body.padding(horizontal = BiliLayout.pageHorizontal)) {
                Column(Modifier.padding(vertical = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(album, style = MaterialTheme.typography.labelLarge)
                    Text("第 ${state.index + 1} / ${state.tracks.size} 首", style = MaterialTheme.typography.bodyMedium)
                    Text(current.title, style = MaterialTheme.typography.headlineMedium)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(
                        if (files == null) "选一次歌词文件夹，然后按曲序逐首匹配。"
                        else "点选文件会保存歌词并进入下一首。重新导入会替换该曲目的歌词。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (files == null) {
                            Button(onClick = { folder.launch(null) }, enabled = !state.busy) { Text("选择文件夹") }
                        } else {
                            OutlinedButton(onClick = { folder.launch(null) }, enabled = !state.busy) { Text("更换文件夹") }
                            OutlinedButton(onClick = vm::skip, enabled = !state.busy) { Text("跳过这首") }
                        }
                    }
                }
                if (files != null) {
                    val choices = files.filterNot { it.uri in state.usedFiles }
                    if (choices.isEmpty()) {
                        EmptyState("没有可选歌词文件", "可更换文件夹，或跳过这首。")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(bottom = BiliLayout.pageBottom)) {
                            items(choices, key = { it.uri.toString() }) { file ->
                                BiliGroupItem(title = file.name, enabled = !state.busy, onClick = { vm.importFile(file) })
                            }
                        }
                    }
                }
            }
        }
    }
}
