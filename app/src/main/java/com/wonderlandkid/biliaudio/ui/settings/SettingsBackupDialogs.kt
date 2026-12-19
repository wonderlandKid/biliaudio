package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.ui.theme.Spacing

/** 从备份文件夹恢复：先选恢复方式（合并 / 仅更新分割点 / 覆盖全库）。 */
@Composable
internal fun TreeImportModeDialog(
    mode: ArchiveImportMode,
    onModeChange: (ArchiveImportMode) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从备份恢复") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = "读取本应用导出的备份文件夹，请选择恢复方式：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TreeImportModeOption(
                    label = "合并导入",
                    description = "按 BV + 分 P 匹配：不存在新建，已存在更新元信息与分曲",
                    selected = mode == ArchiveImportMode.MERGE,
                    onSelect = { onModeChange(ArchiveImportMode.MERGE) },
                )
                TreeImportModeOption(
                    label = "仅更新分割点",
                    description = "只更新已存在专辑的分曲，不新建专辑、不改元信息",
                    selected = mode == ArchiveImportMode.SEGMENTS_ONLY,
                    onSelect = { onModeChange(ArchiveImportMode.SEGMENTS_ONLY) },
                )
                TreeImportModeOption(
                    label = "覆盖全库",
                    description = "先校验备份并自动备份当前音乐库，再替换在线专辑",
                    selected = mode == ArchiveImportMode.REPLACE,
                    onSelect = { onModeChange(ArchiveImportMode.REPLACE) },
                    isDanger = true,
                )
                if (mode == ArchiveImportMode.REPLACE) {
                    Text(
                        text = "覆盖会移除备份中没有的在线专辑，以及它们关联的歌单条目和听歌统计；" +
                            "手机文件夹导入的专辑会保留。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "音质、深色模式和「记录诊断日志」会恢复为备份中的设置。" +
                            "需要保留歌单与统计时，请先用「歌单与听歌统计备份」导出。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            val replacing = mode == ArchiveImportMode.REPLACE
            TextButton(
                colors = if (replacing) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else ButtonDefaults.textButtonColors(),
                onClick = onConfirm,
            ) { Text(if (replacing) "覆盖全库" else "开始恢复") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 目录导入模式单选项（AlertDialog 内）。 */
@Composable
private fun TreeImportModeOption(
    label: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
    isDanger: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onSelect)
            .padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isDanger) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 目录导入结果：统计 + 覆盖全库时的自动备份路径。 */
@Composable
internal fun TreeImportResultDialog(
    report: ArchiveImportReport,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val canceled = report.mode == ArchiveImportMode.REPLACE && report.backupFilePath == null
            Text(if (canceled) "覆盖已取消" else "恢复结果")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = "新建 ${report.createdCount} · 更新 ${report.updatedCount} · " +
                        "分曲更新 ${report.segmentsUpdatedCount} · 跳过 ${report.skippedCount} · " +
                        "失败 ${report.failedCount}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (report.mode == ArchiveImportMode.REPLACE) {
                    val backupPath = report.backupFilePath
                    if (backupPath != null) {
                        Text(
                            text = "覆盖前已自动备份：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = backupPath,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = "本次覆盖未修改音乐库。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (report.parseErrors.isNotEmpty()) {
                    Text(
                        text = "有 ${report.parseErrors.size} 条导入提示",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                report.parseErrors.take(3).forEach { error ->
                    Text(error.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("确定") }
        },
    )
}
