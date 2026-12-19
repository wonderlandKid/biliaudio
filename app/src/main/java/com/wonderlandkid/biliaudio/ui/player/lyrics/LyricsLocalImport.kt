package com.wonderlandkid.biliaudio.ui.player.lyrics

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wonderlandkid.biliaudio.data.lyrics.readLocalLyricsFile
import com.wonderlandkid.biliaudio.player.lyrics.CurrentLyricsSession
import com.wonderlandkid.biliaudio.player.lyrics.LyricsImportTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 本地歌词导入：发起时绑定目标曲；文件选择/读取期间切歌则取消，避免写到下一首。
 */
@Composable
internal fun rememberLyricsLocalImporter(
    session: CurrentLyricsSession,
    context: Context,
    scope: CoroutineScope,
): () -> Unit {
    var pendingImportTarget by remember { mutableStateOf<LyricsImportTarget?>(null) }
    val localLyricsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val target = pendingImportTarget
        pendingImportTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val file = readLocalLyricsFile(context.contentResolver, uri)
                session.importLocal(target, file.raw, file.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                session.notify(e.message ?: "歌词导入失败")
            }
        }
    }
    return {
        val target = session.beginLocalImport()
        if (target == null) {
            session.notify("当前没有可导入的曲目")
        } else {
            pendingImportTarget = target
            localLyricsPicker.launch(arrayOf("*/*"))
        }
    }
}
