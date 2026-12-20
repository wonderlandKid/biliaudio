package com.wonderlandkid.biliaudio.util

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** SAF 提供的文件大小可能为空或不准，按实际读到的字节限流。流由调用方关闭。 */
internal fun InputStream.readBounded(limit: Int, tooLarge: String): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (count > limit - output.size()) throw IOException(tooLarge)
        output.write(buffer, 0, count)
    }
}
