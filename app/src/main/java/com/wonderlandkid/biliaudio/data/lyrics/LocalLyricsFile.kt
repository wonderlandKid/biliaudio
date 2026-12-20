package com.wonderlandkid.biliaudio.data.lyrics

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LocalLyricsFile(val name: String, val raw: String)

private const val MAX_FILE_BYTES = 1024 * 1024

internal suspend fun readLocalLyricsFile(resolver: ContentResolver, uri: Uri, knownName: String? = null): LocalLyricsFile =
    withContext(Dispatchers.IO) {
        val name = knownName ?: resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }.orEmpty()
        val raw = resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > MAX_FILE_BYTES) throw IOException("歌词文件过大（最大 1 MB）")
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF")
        } ?: throw IOException("无法读取该歌词文件")
        if (raw.isBlank()) throw IOException("歌词文件为空")
        if (!LyricsParser.isValid(raw, name) || LyricsParser.parse(raw).lines.isEmpty()) {
            throw IOException("无法解析歌词文件（支持 LRC、YRC、TTML 和纯文本）")
        }
        LocalLyricsFile(name.ifBlank { "本地歌词" }, raw)
    }
