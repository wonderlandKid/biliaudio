package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.BiliGroupHeader
import com.wonderlandkid.biliaudio.ui.components.BiliGroupItem
import com.wonderlandkid.biliaudio.ui.components.BiliNavigationRow
import com.wonderlandkid.biliaudio.ui.components.BiliGroupSectionTitle
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun LazyListScope.settingsBackupSection(
    isExportingTree: Boolean,
    isImportingTree: Boolean,
    lastAutoBackupAt: Long?,
    onImportShareClick: () -> Unit,
    onExportTreeClick: () -> Unit,
    onImportTreeClick: () -> Unit,
    onExportUserData: () -> Unit,
    onImportUserData: () -> Unit,
) {
    item(key = "backup_title", contentType = "section_title") {
        SettingsPadded { BiliGroupSectionTitle("备份与恢复") }
    }
    item(key = "backup_restore", contentType = "backup_restore") {
        SettingsPadded {
            BackupRestoreCard(
                isExportingTree = isExportingTree,
                isImportingTree = isImportingTree,
                lastAutoBackupAt = lastAutoBackupAt,
                onImportShareClick = onImportShareClick,
                onExportTreeClick = onExportTreeClick,
                onImportTreeClick = onImportTreeClick,
            )
        }
    }
    item(key = "user_data_backup", contentType = "user_data_backup") {
        SettingsPadded {
            UserDataBackupCard(
                onExport = onExportUserData,
                onImport = onImportUserData,
            )
        }
    }
}

/** 音乐库备份卡片：整库导出/恢复 + 单分享文件导入，动作行整行可点。 */
@Composable
internal fun BackupRestoreCard(
    isExportingTree: Boolean,
    isImportingTree: Boolean,
    lastAutoBackupAt: Long?,
    onImportShareClick: () -> Unit,
    onExportTreeClick: () -> Unit,
    onImportTreeClick: () -> Unit,
) {
    val busy = isExportingTree || isImportingTree
    BiliGroup(contentPadding = PaddingValues(vertical = Spacing.sm)) {
        BiliGroupHeader(
            icon = Icons.Rounded.Backup,
            modifier = Modifier.padding(horizontal = BiliLayout.groupItemHorizontal),
            title = "音乐库备份",
            subtitle = "导出专辑、分曲、封面和设置，或从备份恢复",
        )
        SettingsActionRow(
            icon = Icons.Rounded.Save,
            title = "导出到文件夹",
            description = "选择目标文件夹，同名文件会覆盖",
            enabled = !busy,
            busy = isExportingTree,
            busyText = "导出中…",
            onClick = onExportTreeClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        SettingsActionRow(
            icon = Icons.Rounded.FolderOpen,
            title = "从备份文件夹恢复",
            description = "选择本应用导出的备份文件夹",
            enabled = !busy,
            busy = isImportingTree,
            busyText = "导入中…",
            onClick = onImportTreeClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        BiliNavigationRow(
            icon = Icons.Rounded.FileUpload,
            title = "导入分享文件",
            subtitle = "导入单专辑或分割点 JSON",
            onClick = onImportShareClick,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // ---- 上次自动备份 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BiliLayout.groupItemHorizontal, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "上次自动备份",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = lastAutoBackupAt?.let { formatBackupTime(it) } ?: "暂无自动备份",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Text(
            text = "覆盖恢复前自动备份当前音乐库，保留最近 10 份；覆盖时会应用备份中的音质、深色模式和诊断日志设置。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.padding(start = BiliLayout.groupItemHorizontal, end = BiliLayout.groupItemHorizontal, bottom = Spacing.sm),
        )
    }
}

/** 统一的「图标 + 标题 + 说明」整行动作；忙碌时尾部显示进度。 */
@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
    busyText: String = "处理中…",
) {
    BiliGroupItem(
        title = title,
        subtitle = description,
        onClick = onClick,
        enabled = enabled && !busy,
        leading = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(BiliLayout.leadingIconSize),
            )
        },
        trailing = {
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = busyText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(BiliLayout.navigationArrowSize),
                )
            }
        },
    )
}

/** 歌单与听歌统计备份卡片：独立 JSON 导出/导入。 */
@Composable
internal fun UserDataBackupCard(
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    BiliGroup {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            BiliGroupHeader(
                icon = Icons.Rounded.Backup,
                title = "歌单与听歌统计备份",
                subtitle = "独立 JSON，不含音乐库专辑/分曲/封面/缓存",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                ) { Text("导出") }
                Button(
                    onClick = onImport,
                    modifier = Modifier.weight(1f),
                ) { Text("导入") }
            }
        }
    }
}

/** 自动备份时间展示：yyyy-MM-dd HH:mm */
private fun formatBackupTime(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

internal fun buildUserDataFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "biliaudio-user-data-$stamp.json"
}
