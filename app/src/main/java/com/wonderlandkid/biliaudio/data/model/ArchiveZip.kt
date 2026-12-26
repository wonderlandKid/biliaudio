package com.wonderlandkid.biliaudio.data.model

import com.wonderlandkid.biliaudio.util.readBounded
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** ZIP 只包装 v3 文件。使用中央目录识别截断的包，条目名从不作为磁盘路径。 */
internal object ArchiveZip {
    const val ALBUM = "album.json"
    private const val MIB = 1024 * 1024
    private const val MAX_TOTAL = 64 * MIB
    private const val MAX_FILES = 3000
    private val cover = Regex("covers/[a-f0-9]{64}[.](jpg|png|webp)")

    fun album(json: String) = listOf(ArchiveTreeEntry(ALBUM, json.toByteArray(), "application/json"))

    private fun checkFormat(valid: Boolean, message: String = "请选择哔哩专辑导出的 ZIP 文件") {
        if (!valid) throw ArchiveFormatException(message)
    }

    private fun limit(path: String): Int = when {
        path == ALBUM -> 8 * MIB
        path in listOf("manifest.json", "library.json", "settings.json", "playlists.json") -> MAX_TOTAL
        cover.matches(path) -> 2 * MIB
        else -> throw ArchiveFormatException("ZIP 含有不支持的文件")
    }

    private fun validate(paths: List<String>) {
        checkFormat(paths.size in 1..MAX_FILES && paths.distinct().size == paths.size)
        checkFormat(if (ALBUM in paths) paths.size == 1 else "manifest.json" in paths && "library.json" in paths)
    }

    // SAF 以 wt 打开文件时会截断，全部校验通过后再获取输出流。
    fun write(entries: List<ArchiveTreeEntry>, openOutput: () -> OutputStream) {
        validate(entries.map { it.relativePath })
        checkFormat(entries.sumOf { it.bytes.size.toLong() } <= MAX_TOTAL, "归档内容超过 64 MB")
        for (entry in entries) {
            checkFormat(entry.bytes.size in 1..limit(entry.relativePath), "归档文件大小异常")
        }
        ZipOutputStream(openOutput().buffered()).use { zip ->
            for (entry in entries) {
                zip.putNextEntry(ZipEntry(entry.relativePath))
                zip.write(entry.bytes)
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream, cacheDir: File): List<ArchiveTreeEntry> {
        val temp = File.createTempFile("library-", ".zip", cacheDir)
        try {
            temp.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var remaining = MAX_TOTAL + 2 * MIB
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    remaining -= count
                    checkFormat(remaining >= 0, "ZIP 文件超过 66 MB")
                    out.write(buffer, 0, count)
                }
            }
            return ZipFile(temp).use { zip ->
                checkFormat(zip.size() in 1..MAX_FILES)
                val files = zip.entries().toList()
                validate(files.map { it.name })
                var remaining = MAX_TOTAL
                files.map { file ->
                    val max = minOf(remaining, limit(file.name))
                    checkFormat(file.size in 1L..max.toLong(), "归档内容超限或文件为空")
                    val bytes = zip.getInputStream(file).use { it.readBounded(max, "归档内容超限") }
                    checkFormat(bytes.size.toLong() == file.size && CRC32().apply { update(bytes) }.value == file.crc,
                        "ZIP 文件校验失败")
                    remaining -= bytes.size
                    ArchiveTreeEntry(file.name, bytes)
                }
            }
        } catch (_: ZipException) {
            throw ArchiveFormatException("ZIP 文件损坏或格式不正确，请重新导出")
        } finally {
            temp.delete()
        }
    }
}
