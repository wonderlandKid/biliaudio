package com.wonderlandkid.biliaudio.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wonderlandkid.biliaudio.ui.components.BiliGroup
import com.wonderlandkid.biliaudio.ui.components.EmptyState
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import com.wonderlandkid.biliaudio.util.writeDocument
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 诊断日志页（设置 → 诊断与维护 → 诊断日志）。
 * 日志来自 [Diag] 内存环形缓冲，页面每 1.5s 刷新并跟随末尾；支持复制、清空和导出。
 */
@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var lines by remember { mutableStateOf(emptyList<String>()) }
    // 用户手动上滚后暂停跟随，滚回底部恢复。
    var autoFollow by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val deviceInfo = remember { Diag.deviceInfo(context) }
    val showSnackbar: (String) -> Unit = { message ->
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun refresh() {
        val snapshot = Diag.snapshot()
        lines = if (snapshot.isBlank()) emptyList() else snapshot.split('\n')
    }

    LaunchedEffect(Unit) {
        refresh()
        while (isActive) {
            delay(1500)
            refresh()
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                autoFollow = !listState.canScrollForward
            }
        }
    }
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty() && autoFollow) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            isExporting = true
            scope.launch {
                val ok = exportDiagLog(context, uri)
                isExporting = false
                snackbarHostState.showSnackbar(
                    if (ok) "日志已导出（${lines.size} 行）" else "导出失败，请重试",
                )
            }
        }
    }

    val copyAll: () -> Unit = {
        val text = Diag.snapshot()
        val message = if (text.isBlank()) {
            "暂无日志可复制"
        } else {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("BiliAudio 诊断日志", text))
            "已复制全部日志（${lines.size} 行）"
        }
        showSnackbar(message)
    }

    BiliDetailScaffold(
        onBack = onBack,
        title = "诊断日志",
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = Spacing.lg),
        ) {
            DiagInfoCard(deviceInfo = deviceInfo, lineCount = lines.size)
            Spacer(Modifier.height(Spacing.md))
            DiagActionButtons(
                isExporting = isExporting,
                onRefresh = {
                    refresh()
                    showSnackbar("已刷新")
                },
                onCopyAll = copyAll,
                onExport = { exportLauncher.launch(defaultDiagFileName()) },
                onClear = { showClearConfirm = true },
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = "复现问题后，点「复制全部」或「导出」把日志发给开发者帮定位。" +
                    "日志只包含播放、缓冲、网络、导入等技术链路信息，不含账号 Cookie 等敏感数据。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.sm))
            DiagLogPanel(
                lines = lines,
                listState = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Spacer(Modifier.height(Spacing.lg))
        }
    }

    if (showClearConfirm) {
        val dismiss = { showClearConfirm = false }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("清空诊断日志？") },
            text = { Text("清空后无法恢复；如需保留日志请先「复制全部」或「导出」。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        dismiss()
                        Diag.clear()
                        refresh()
                        showSnackbar("已清空日志")
                    },
                ) {
                    Text("清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DiagInfoCard(deviceInfo: String, lineCount: Int) {
    BiliGroup(contentPadding = PaddingValues(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "设备与版本",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            ) {
                Text(
                    text = "日志 $lineCount 行",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = deviceInfo,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = "Logcat tag：BiliDiag（adb logcat -s BiliDiag）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DiagActionButtons(
    isExporting: Boolean,
    onRefresh: () -> Unit,
    onCopyAll: () -> Unit,
    onExport: () -> Unit,
    onClear: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        DiagActionButton("刷新", Icons.Rounded.Refresh, onRefresh, Modifier.weight(1f))
        DiagActionButton("复制全部", Icons.Rounded.ContentCopy, onCopyAll, Modifier.weight(1f))
    }
    Spacer(Modifier.height(Spacing.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        DiagActionButton(
            label = if (isExporting) "导出中…" else "导出",
            icon = Icons.Rounded.FileDownload,
            onClick = onExport,
            modifier = Modifier.weight(1f),
            enabled = !isExporting,
        )
        DiagActionButton("清空", Icons.Rounded.DeleteOutline, onClear, Modifier.weight(1f), dangerous = true)
    }
}

@Composable
private fun DiagActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dangerous: Boolean = false,
) {
    val colors = if (dangerous) {
        ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
    } else {
        ButtonDefaults.outlinedButtonColors()
    }
    val border = if (dangerous) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
    } else {
        ButtonDefaults.outlinedButtonBorder(enabled)
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = Spacing.sm),
        colors = colors,
        border = border,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.xs))
        Text(label)
    }
}

@Composable
private fun DiagLogPanel(
    lines: List<String>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        if (lines.isEmpty()) {
            EmptyState(
                title = "暂无日志",
                description = "操作 App（播放 / 导入 / 网络请求）后，日志会实时出现在这里。",
                modifier = Modifier.fillMaxSize(),
                icon = {
                    Text(
                        text = "BiliDiag",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                },
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Spacing.md),
            ) {
                itemsIndexed(items = lines, key = { index, _ -> index }) { _, line ->
                    val isErrorLine = line.contains("failed", ignoreCase = true) ||
                        line.contains("exception", ignoreCase = true) ||
                        line.contains("error", ignoreCase = true)
                    val color = if (isErrorLine) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                        ),
                        color = color,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }
    }
}

private suspend fun exportDiagLog(context: Context, uri: Uri): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val content = buildString {
                appendLine("BiliAudio 诊断日志")
                appendLine(Diag.deviceInfo(context))
                appendLine("导出时间: " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                appendLine("-----------------------------")
                append(Diag.snapshot())
            }
            context.writeDocument(uri) { it.write(content.toByteArray()) }
        }.isSuccess
    }

/** 默认导出文件名：bili-diag-yyyyMMdd-HHmm.log */
private fun defaultDiagFileName(): String =
    "bili-diag-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.log"
