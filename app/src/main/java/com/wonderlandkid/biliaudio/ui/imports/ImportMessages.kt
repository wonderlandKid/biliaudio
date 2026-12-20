package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.model.ArchiveFormatException
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.data.model.BiliApiException
import com.wonderlandkid.biliaudio.data.model.ImportResult
import java.io.IOException

/** 把底层异常转换为用户可读的中文提示。 */
internal fun friendlyError(t: Throwable): String = when (t) {
    is ArchiveFormatException -> t.message?.takeIf { it.isNotBlank() } ?: "归档文件格式不正确"

    is BiliApiException -> t.message?.takeIf { it.isNotBlank() }
        ?: "B 站接口错误${t.code?.let { "（code $it）" } ?: ""}"

    is IOException -> "网络连接失败，请检查网络后重试"
    is SecurityException -> "没有访问权限"
    else -> t.message?.takeIf { it.isNotBlank() } ?: "操作失败，请稍后重试"
}

/** 归档预览/导入的异常提示（ArchiveFormatException 的 message 可直接展示）。 */
internal fun archiveErrorMessage(t: Throwable): String = when (t) {
    is ArchiveFormatException -> t.message?.takeIf { it.isNotBlank() } ?: "归档文件格式不正确"
    else -> friendlyError(t)
}

/** 本地专辑文件夹导入的异常提示；null 表示交由调用方回退到通用文案。 */
internal fun localImportErrorMessage(error: Exception): String? = when (error) {
    is SecurityException -> "无法读取所选文件夹，请重新授权"
    is IllegalArgumentException, is IOException -> error.localizedMessage
    else -> null
}

/** 归档文件读取失败提示。 */
internal fun archiveFileReadError(t: Throwable): String = when (t) {
    is IOException -> t.message?.takeIf { it.isNotBlank() } ?: "无法读取该文件"
    is SecurityException -> "没有文件访问权限"
    else -> t.message?.takeIf { it.isNotBlank() } ?: "未知错误"
}

/** 导入成功提示：0 首表示未分割专辑（整张按一首播放）。 */
internal fun ImportResult.Success.successMessage(): String {
    val action = if (updatedExisting) "已更新已有专辑" else "导入成功"
    val details = if (trackCount == 0) "（未分割，整张专辑按一首播放）" else "，共 $trackCount 首"
    return "$action：《$albumTitle》$details"
}

/** 归档导入完成后的 Snackbar 摘要。 */
internal fun archiveReportSummary(report: ArchiveImportReport): String = buildString {
    append("归档导入完成：")
    append("新建 ${report.createdCount}")
    append(" / 更新 ${report.updatedCount}")
    append(" / 分曲更新 ${report.segmentsUpdatedCount}")
    append(" / 跳过 ${report.skippedCount}")
    append(" / 失败 ${report.failedCount}")
}
