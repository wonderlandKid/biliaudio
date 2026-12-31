package com.wonderlandkid.biliaudio.ui.settings

import com.wonderlandkid.biliaudio.ui.cacheTimeLabel
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.CancellationException
import kotlin.math.abs

@Composable
internal fun UpgradeSheet(upgrade: CacheUpgrade, batchState: State<UpgradeRun?>, close: () -> Unit) {
    BiliBottomSheet(close) {
        Column(Modifier.fillMaxWidth().padding(vertical = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text("批量升级标准无损", Modifier.padding(horizontal = Spacing.lg), style = MaterialTheme.typography.titleLarge)
            val batch = batchState.value
            if (batch == null) UpgradePicker(upgrade)
            else UpgradeStatus(batch, upgrade, close)
        }
    }
}

@Composable
private fun ColumnScope.UpgradePicker(upgrade: CacheUpgrade) {
    var plan by remember { mutableStateOf<UpgradePlan?>(null) }
    var status by remember { mutableStateOf("正在读取缓存…") }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    var choose by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        failed = false
        try {
            if (selection == null) {
                selection = upgrade.pending()
                if (!selection.isNullOrEmpty()) {
                    choose = true
                    return@LaunchedEffect
                }
            }
            plan = upgrade.scan(selection.orEmpty()) { i, total -> status = "正在检查 Hi-Res 音轨 · $i / $total" }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "读取缓存失败"
            failed = true
        }
    }
    val inset = Modifier.padding(horizontal = Spacing.lg)
    if (choose) {
        Text("上次升级中断。继续时会跳过已完成、删除或更换的缓存，未完成的分 P 需重新处理。", inset)
        Row(inset.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ selection = emptySet(); choose = false; attempt++ }) { Text("重新选择") }
            Button({ choose = false; attempt++ }) { Text("查看剩余任务") }
        }
        return
    }
    val ready = plan
    if (ready == null) {
        Text(status, inset)
        if (!failed) LinearProgressIndicator(inset.fillMaxWidth())
        else TextButton({ attempt++ }, inset) { Text("重试") }
        return
    }
    val groups = remember(ready) { ready.pages.groupBy { it.album.id } }
    val restoring = !selection.isNullOrEmpty()
    var selected by remember(ready) { mutableStateOf(groups.filterValues { pages -> restoring || pages.none { it.original.isHiRes } }.keys) }
    val chosen = ready.pages.filter { it.album.id in selected }
    Text(if (restoring) "上次任务剩余 ${ready.pages.size} P · 开始后重新确认音源" else "已是标准无损 ${ready.standard} · 不支持 ${ready.unavailable} · 未确认 ${ready.unknown}（按分 P）",
        inset, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(inset.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (groups.isEmpty()) "暂无可升级的缓存" else "可处理 ${groups.size} 张", Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium)
        TextButton({ selection = emptySet(); plan = null; attempt++ }) { Text(if (restoring) "扫描全部" else "重新扫描") }
        if (groups.isNotEmpty()) TextButton({ selected = if (selected.size == groups.size) emptySet() else groups.keys }) {
            Text(if (selected.size == groups.size) "取消全选" else "全选")
        }
    }
    if (groups.isEmpty()) return
    LazyColumn(Modifier.weight(1f, fill = false)) {
        items(groups.keys.toList(), key = { it }, contentType = { "upgrade" }) { id ->
            val pages = groups.getValue(id)
            val album = pages.first().album
            val local = pages.count { it.original.isHiRes }
            val mode = when (local) {
                0 -> "下载后转换"
                pages.size -> "本机转换 Hi-Res"
                else -> "下载 + 本机转换"
            }
            BiliGroupItem(album.title, subtitle = "$mode · ${pages.size} P · ${album.artist}",
                leading = { CoverImage(album.coverLocalPath ?: album.coverUrl, Modifier.size(48.dp)) },
                trailing = { Checkbox(id in selected, onCheckedChange = null) },
                onClick = { selected = if (id in selected) selected - id else selected + id })
        }
    }
    Surface(inset.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(if (chosen.isEmpty()) "请选择要处理的专辑" else estimateUpgrade(chosen), style = MaterialTheme.typography.titleSmall)
            Text(if (chosen.any { it.original.isHiRes }) "原始 Hi-Res 将替换为 16 位 FLAC，最高 48 kHz。"
                else "只处理已缓存且有无损源的分 P。转换期间需要额外空间。", style = MaterialTheme.typography.bodySmall)
            Button({ upgrade.start(chosen) }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty()) {
                Text("开始处理 · ${selected.size} 张")
            }
        }
    }
}

@Composable
private fun estimateUpgrade(pages: List<UpgradePage>): String {
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, abs(bytes))
    val traffic = if (pages.any { it.download == null }) "下载量待定" else "下载约 " + size(pages.sumOf { it.download ?: 0 })
    fun delta(rate: Int): String {
        val bytes = pages.sumOf { it.album.durationMs * rate / 8 - it.original.bytes }
        return (if (bytes < 0) "−" else "+") + size(bytes)
    }
    return "$traffic · 空间变化约 ${delta(standardFlacKbps.first)} 至 ${delta(standardFlacKbps.last)}"
}

@Composable
private fun ColumnScope.UpgradeStatus(batch: UpgradeRun, upgrade: CacheUpgrade, close: () -> Unit) {
    val inset = Modifier.padding(horizontal = Spacing.lg)
    Text("${batch.result ?: "正在处理"} · ${batch.done} / ${batch.total} P · 失败 ${batch.failed.size}", inset)
    if (batch.result == null) {
        if (batch.download == null && batch.conversion == null) LinearProgressIndicator(inset.fillMaxWidth())
        batch.download?.let { StageProgress(it, if (it.waiting) "等待转换" else "下载") }
        batch.conversion?.let { StageProgress(it, "转换") }
        Text(if (batch.stalled) "任务曾长时间停顿，若锁屏时反复出现，请检查系统省电限制。" else "可锁屏或收起面板，取消后保留已完成的缓存。", inset, style = MaterialTheme.typography.bodySmall)
        Row(inset) {
            TextButton({ upgrade.cancel() }) { Text("取消任务") }
            Spacer(Modifier.weight(1f))
            Button(close) { Text("后台继续") }
        }
    } else {
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(batch.failed, key = { it.original.filePath }, contentType = { "failed" }) {
                BiliGroupItem(it.album.title, subtitle = "P${it.album.page} · 未替换")
            }
        }
        Row(inset) {
            if (batch.failed.isNotEmpty()) TextButton({ upgrade.start(batch.failed) }) { Text("重试失败项") }
            Spacer(Modifier.weight(1f))
            Button({ close(); upgrade.reset() }) { Text("完成") }
        }
    }
}

@Composable
private fun StageProgress(stage: UpgradeStage, label: String) {
    val fraction = stage.fraction
    Column(Modifier.padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Text(stage.page.album.title, Modifier.weight(1f).padding(horizontal = Spacing.sm),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!stage.waiting && stage.speed != null) Text("%.1f MB/s  ".format(stage.speed), style = MaterialTheme.typography.bodySmall)
            stage.seconds?.let { Text("约剩 ${it.cacheTimeLabel()}  ", style = MaterialTheme.typography.bodySmall) }
            if (fraction != null) Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
        }
        if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}
