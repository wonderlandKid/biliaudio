package com.wonderlandkid.biliaudio.ui.imports

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 归档文件大小上限：比 Codec 的 5 MB 校验略宽，让 Codec 给出更准确的提示。 */
internal const val MAX_ARCHIVE_FILE_BYTES = 8 * 1024 * 1024

/**
 * 读取文本文件（UTF-8，带体积上限）。
 * 返回 (文件名, 文本内容)；异常信息为中文，可直接展示。
 */
internal suspend fun readArchiveTextFile(
    context: Context,
    uri: Uri,
    maxBytes: Int,
): Pair<String, String> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val displayName = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull() ?: "导入文本"
    val bytes = resolver.openInputStream(uri)?.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("文件过大（超过 ${maxBytes / 1024 / 1024} MB）")
            }
            output.write(buffer, 0, read)
        }
        output.toByteArray()
    } ?: throw IOException("无法打开所选文件")
    val text = String(bytes, Charsets.UTF_8)
    if (text.isBlank()) throw IOException("文件内容为空")
    displayName to text
}
