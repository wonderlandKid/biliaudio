package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.wonderlandkid.biliaudio.data.net.BiliConstants
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.readBounded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 专辑封面仓库实现：
 * - 远程封面：按 URL 下载图片（用于导出 B 站原始封面）；
 * - 封面文件：解码图片 → 缩放（长边 ≤1080）→ 压缩 JPEG(88) 存到 `files/covers/album-<id>-<ts>.jpg`；
 * - 保存新封面时删除该专辑旧封面文件。
 */
class AlbumCoverRepositoryImpl(context: Context) : AlbumCoverRepository {

    private val appContext = context.applicationContext
    private val coversDir: File = File(appContext.filesDir, "covers")
    private val client = defaultClient()

    override suspend fun fetchCoverBytes(url: String): ByteArray? =
        runCatching { fetchImage(url) }
            .onSuccess { Diag.log(TAG, "cover download bytes=${it?.size ?: 0}") }
            .onFailure {
                if (it is CancellationException) throw it
                Diag.log(TAG, "cover download failed: ${it.javaClass.simpleName}")
            }
            .getOrNull()

    private suspend fun fetchImage(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        val request = Request.Builder()
            .url(normalizeImageUrl(url))
            .headers(IMAGE_HEADERS)
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val contentType = response.header("Content-Type").orEmpty()
            if (contentType.isNotEmpty() && !contentType.startsWith("image/")) return@use null
            val length = response.body.contentLength()
            if (length > MAX_IMAGE_BYTES) return@use null
            response.body.byteStream().readBounded(MAX_IMAGE_BYTES, "图片过大").takeIf { it.isNotEmpty() }
        }
    }

    override suspend fun saveAlbumCover(albumId: Long, bytes: ByteArray): String? =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty()) return@withContext null
            val bitmap = runCatching {
                val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            }.getOrNull() ?: run {
                Diag.log(TAG, "save cover decode failed album=$albumId bytes=${bytes.size}")
                return@withContext null
            }

            val scaled = scaleDown(bitmap, MAX_EDGE_PX).also {
                if (it !== bitmap) bitmap.recycle()
            }
            val file = File(coversDir, "album-$albumId-${System.currentTimeMillis()}.jpg")
            runCatching {
                coversDir.mkdirs()
                FileOutputStream(file).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
            }.onFailure {
                Diag.log(TAG, "save cover write failed album=$albumId", it)
                scaled.recycle()
                return@withContext null
            }
            scaled.recycle()

            // 删除该专辑旧的本地封面（保留刚写入的文件）
            coversDir.listFiles { candidate -> candidate.name.startsWith("album-$albumId-") }
                ?.filter { it.absolutePath != file.absolutePath }
                ?.forEach { runCatching { it.delete() } }

            Diag.log(TAG, "save cover album=$albumId bytes=${file.length()} path=${file.name}")
            file.absolutePath
        }

    override fun deleteAlbumCoverFile(path: String?) {
        val file = path?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        if (file.isFile) runCatching { file.delete() }
    }

    private fun scaleDown(source: Bitmap, maxEdge: Int): Bitmap {
        val edge = maxOf(source.width, source.height)
        if (edge <= maxEdge) return source
        val scale = maxEdge.toFloat() / edge
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private companion object {
        const val TAG = "Cover"
        const val MAX_EDGE_PX = 1080
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

        val IMAGE_HEADERS: Headers = Headers.Builder()
            .add("User-Agent", BiliConstants.USER_AGENT)
            .add("Referer", BiliConstants.REFERER)
            .add("Accept", "image/*")
            .build()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()

        /** 远程图片 URL 统一升级 https（部分接口返回 http）。 */
        fun normalizeImageUrl(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("http://")) "https://" + trimmed.removePrefix("http://") else trimmed
        }
    }
}
