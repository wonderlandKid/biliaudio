package com.wonderlandkid.biliaudio.ui.imports

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.wonderlandkid.biliaudio.data.model.ArchiveZip
import java.io.IOException

internal suspend fun readArchiveZip(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val displayName = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull() ?: "音乐库 ZIP"
    val entries = resolver.openInputStream(uri)?.use { ArchiveZip.read(it, context.cacheDir) }
        ?: throw IOException("无法打开所选文件")
    displayName to entries
}
