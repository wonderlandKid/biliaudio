package com.wonderlandkid.biliaudio.ui.components

import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.replaceCover
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import kotlinx.coroutines.CancellationException

/** 导入和详情页共用。封面失败不撤销已完成的专辑导入。 */
internal suspend fun applyCoverSelection(
    albumId: Long,
    pick: CoverPick?,
    albumCoverRepository: AlbumCoverRepository,
    albumRepository: AlbumRepository,
): String? {
    if (pick == null) return null
    return try {
        val bytes = when (pick) {
            is CoverPick.LocalImage -> pick.bytes
            CoverPick.RestoreBilibili -> null
        }
        check(albumCoverRepository.replaceCover(albumRepository, albumId, bytes)) { "封面图片保存失败" }
        null
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        "封面设置失败：${t.message?.takeIf { it.isNotBlank() } ?: "未知错误"}"
    }
}
