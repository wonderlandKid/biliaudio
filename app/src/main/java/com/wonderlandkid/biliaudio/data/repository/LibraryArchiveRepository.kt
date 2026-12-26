package com.wonderlandkid.biliaudio.data.repository

import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.data.model.ArchivePreview
import com.wonderlandkid.biliaudio.data.model.ArchiveTreeEntry

/** 整库和单专辑共用 ZIP 传输，内部格式见 docs/LIBRARY_ARCHIVE.md。 */
interface LibraryArchiveRepository {
    suspend fun previewEntries(entries: List<ArchiveTreeEntry>, mode: ArchiveImportMode): ArchivePreview

    /** 导出单张专辑为 JSON 文本；专辑不存在返回 null。 */
    suspend fun exportAlbumJson(albumId: Long): String?

    /**
     * 导出整库 bundle 的全部文件：
     * ```
     * manifest.json    // 文件清单 + sha256
     * library.json     // 专辑 + 分曲（封面只引用 hash）
     * settings.json    // 可移植设置白名单
     * covers/<sha256>  // 内容寻址封面
     * ```
     * 通过 SAF 写出 ZIP。
     */
    suspend fun exportTreeEntries(): List<ArchiveTreeEntry>

    /**
     * 从 ZIP 导入：校验 manifest + 各域文件，再按 [mode] 导入 library 域；
     * settings 默认只在「覆盖全库」时恢复。
     */
    suspend fun importTreeEntries(entries: List<ArchiveTreeEntry>, mode: ArchiveImportMode): ArchiveImportReport

    /** 最近一次「覆盖全库」自动备份的时间（毫秒），没有返回 null。 */
    fun lastAutoBackupAt(): Long?
}
