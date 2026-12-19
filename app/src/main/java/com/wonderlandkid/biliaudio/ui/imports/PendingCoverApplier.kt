package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 把预览里选中的封面应用到刚导入的专辑。
 * 失败只返回「封面设置失败…」提示，不影响导入结果；成功或无需应用返回 null。
 */
internal suspend fun applyPendingCover(
    albumId: Long,
    pick: CoverPick?,
    albumCoverRepository: AlbumCoverRepository,
    albumRepository: AlbumRepository,
): String? {
    if (pick == null) return null
    return try {
        when (pick) {
            is CoverPick.LocalImage -> {
                val path = withContext(Dispatchers.IO) {
                    albumCoverRepository.saveAlbumCover(albumId, pick.bytes)
                } ?: error("封面图片保存失败")
                withContext(Dispatchers.IO) { albumRepository.updateAlbumCover(albumId, path) }
            }

            is CoverPick.NetEase -> {
                val bytes = withContext(Dispatchers.IO) {
                    albumCoverRepository.fetchCoverBytes(pick.candidate.fullUrl)
                } ?: error("封面下载失败，请检查网络后重试")
                val path = withContext(Dispatchers.IO) {
                    albumCoverRepository.saveAlbumCover(albumId, bytes)
                } ?: error("封面图片保存失败")
                withContext(Dispatchers.IO) { albumRepository.updateAlbumCover(albumId, path) }
            }

            CoverPick.RestoreBilibili -> withContext(Dispatchers.IO) {
                albumRepository.updateAlbumCover(albumId, null)
            }
        }
        null
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        "封面设置失败：${t.message?.takeIf { it.isNotBlank() } ?: "未知错误"}"
    }
}
