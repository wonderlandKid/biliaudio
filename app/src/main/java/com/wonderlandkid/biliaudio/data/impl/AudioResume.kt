package com.wonderlandkid.biliaudio.data.impl

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import okhttp3.Request
import okhttp3.Response

/** 只在同一分 P、同一已解析音轨的备用地址之间共享，绝不复用上次任务的临时文件。 */
internal data class AudioResume(val total: Long, val etag: String?, val offset: Long = 0) {
    // 没有强 ETag 时回读接缝，确认备用线路的字节与已写入的尾部一致。
    private val start = if (etag != null) offset else (offset - 65536).coerceAtLeast(0)

    fun request(builder: Request.Builder) {
        builder.header("Range", "bytes=$start-")
        if (etag != null) builder.header("If-Range", etag)
    }

    fun matches(response: Response, first: Long, last: Long): Boolean =
        response.code == 206 && response.header("Content-Range") == "bytes $first-$last/$total" &&
            (etag == null || response.header("ETag") == etag) &&
            response.body.contentLength().let { it == -1L || it == last - first + 1 }

    fun verify(response: Response, input: InputStream, file: File) {
        if (!matches(response, start, total - 1) || file.length() != offset) throw IOException("续传区间或音轨已变化")
        if (start == offset) return
        val tail = ByteArray((offset - start).toInt())
        RandomAccessFile(file, "r").use { it.seek(start); it.readFully(tail) }
        val incoming = ByteArray(tail.size)
        java.io.DataInputStream(input).readFully(incoming)
        if (!tail.contentEquals(incoming)) throw IOException("续传音频内容不匹配")
    }

    companion object {
        fun from(response: Response): AudioResume? {
            val length = response.body.contentLength().takeIf { it > 0 } ?: return null
            val tag = response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') }
            return AudioResume(length, tag)
        }
    }
}
