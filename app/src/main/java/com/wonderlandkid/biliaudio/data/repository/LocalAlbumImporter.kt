package com.wonderlandkid.biliaudio.data.repository

import android.net.Uri

interface LocalAlbumImporter {
    suspend fun importFolder(tree: Uri): FolderResult
    suspend fun restoreFolderAccess(albumId: Long, tree: Uri)

    data class Result(
        val albumId: Long,
        val title: String,
        val trackCount: Int,
        val alreadyImported: Boolean = false,
        val metadataIncomplete: Boolean = false,
    )

    /** 一张专辑导入失败时保留名称，便于批量导入后逐条说明。 */
    data class Failure(val folderName: String, val message: String)

    /**
     * 选择专辑文件夹时 [albums] 只有一项；选择艺术家文件夹时每张专辑一项。
     * [skippedFolders] 是艺术家文件夹下没有音频的子文件夹数量。
     */
    data class FolderResult(
        val albums: List<Result>,
        val isArtistFolder: Boolean = false,
        val skippedFolders: Int = 0,
        val failures: List<Failure> = emptyList(),
    ) {
        val importedCount: Int get() = albums.count { !it.alreadyImported }
        val existingCount: Int get() = albums.count { it.alreadyImported }
    }
}
