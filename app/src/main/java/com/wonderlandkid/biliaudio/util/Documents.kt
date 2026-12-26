package com.wonderlandkid.biliaudio.util

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.io.OutputStream

/** 在 IO 线程调用。显式截断，避免覆盖较短文件后残留旧内容。 */
internal fun Context.writeDocument(uri: Uri, write: (OutputStream) -> Unit) {
    val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("无法写入所选文件")
    stream.use(write)
}
