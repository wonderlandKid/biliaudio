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
import com.wonderlandkid.biliaudio.data.net.coverReferer
import com.wonderlandkid.biliaudio.data.net.searchNetEaseCovers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 专辑封面仓库实现：
 * - 远程封面：按 URL 下载图片（B 站原图及网易云候选）；
 * - 封面文件：解码图片 → 缩放（长边 ≤1080）→ 压缩 JPEG(88) 存到 `files/covers/album-<id>-<随机后缀>.jpg`；
 * - 新文件独立写入，旧封面由专辑仓库在数据库提交后清理。
 */
class AlbumCoverRepositoryImpl(context: Context) : AlbumCoverRepository {

    private val appContext = context.applicationContext
    private val coversDir: File = File(appContext.filesDir, "covers")
    private val client = defaultClient()

    override suspend fun searchCovers(query: String) = client.searchNetEaseCovers(query)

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
        val image = normalizeImageUrl(url).toHttpUrl()
        val request = Request.Builder()
            .url(image)
            .header("Referer", coverReferer(image.host))
            .header("User-Agent", BiliConstants.USER_AGENT)
            .header("Accept", "image/*")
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
            val file = try {
                coversDir.mkdirs()
                val target = File.createTempFile("album-$albumId-", ".jpg", coversDir)
                try {
                    FileOutputStream(target).use { check(scaled.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                    target
                } catch (e: Exception) {
                    target.delete()
                    throw e
                }
            } catch (e: Exception) {
                Diag.log(TAG, "save cover write failed album=$albumId", e)
                return@withContext null
            } finally {
                scaled.recycle()
            }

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
