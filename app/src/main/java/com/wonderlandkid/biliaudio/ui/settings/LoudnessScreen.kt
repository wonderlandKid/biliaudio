package com.wonderlandkid.biliaudio.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.loudness.*
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal enum class LoudnessPage(val title: String) {
    Home("响度管理"), Policy("播放策略"), Library("响度资料库"), Tasks("分析任务"), Advanced("高级设置");
    val route get() = "loudness/${name.lowercase()}"
}

@Composable
internal fun LoudnessScreen(page: LoudnessPage, onBack: () -> Unit, open: (LoudnessPage) -> Unit, logs: () -> Unit) {
    val manager = rememberAppContainer().normalization
    val options by manager.options.collectAsStateWithLifecycle()
    BiliDetailScaffold(onBack = onBack, title = page.title) { padding ->
        if (page == LoudnessPage.Library) {
            LoudnessLibrary(manager, options, Modifier.padding(padding))
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                when (page) {
                    LoudnessPage.Home -> {
                        item { MainControls(manager, options) }
                        item { CurrentCard() }
                        item { ManagementLinks(manager, options, open) }
                    }
                    LoudnessPage.Policy -> item { Policy(manager, options) }
                    LoudnessPage.Advanced -> item { Advanced(manager, options, logs) }
                    LoudnessPage.Tasks -> item { Tasks(manager, options) }
                    LoudnessPage.Library -> Unit
                }
            }
        }
    }
}

@Composable
private fun MainControls(manager: Normalization, options: Options) {
    BiliGroup {
        BiliGroupHeader(Icons.Rounded.GraphicEq, "自动响度归一化", "播放策略和增益参数在下次开始队列时生效")
        Toggle("启用归一化", options.enabled, "关闭后按原始音量播放") {
            manager.update(options.copy(enabled = it))
        }
        BiliGroupDivider()
        BiliGroupItem("目标响度", subtitle = "${options.target} LUFS · 可在高级设置自定义")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            for ((db, label) in listOf(-18 to "柔和", -16 to "标准", -14 to "响亮")) {
                FilterChip(selected = options.target == db, onClick = { manager.update(options.copy(target = db)) },
                    label = { Text("$label\n$db LUFS") }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ManagementLinks(manager: Normalization, options: Options, open: (LoudnessPage) -> Unit) {
    val scan by manager.scan.collectAsStateWithLifecycle()
    val rows by manager.rows.collectAsStateWithLifecycle()
    BiliGroup {
        BiliNavigationRow("播放策略", { open(LoudnessPage.Policy) }, icon = Icons.Rounded.Tune,
            subtitle = "专辑${options.album.label} · 歌单${options.playlist.label}")
        BiliNavigationRow("响度资料库", { open(LoudnessPage.Library) }, icon = Icons.Rounded.LibraryMusic,
            subtitle = "已分析 ${rows.count { it.complete }} / ${rows.size} 首")
        BiliNavigationRow("分析任务", { open(LoudnessPage.Tasks) }, icon = Icons.Rounded.GraphicEq,
            subtitle = "${scan.status(options)} · ${scan.done}/${scan.total} 首")
        BiliNavigationRow("高级设置", { open(LoudnessPage.Advanced) }, icon = Icons.Rounded.Settings,
            subtitle = "增益上限、峰值保护和未完成时的处理")
    }
}

@Composable
private fun Policy(manager: Normalization, options: Options) {
    val app = rememberAppContainer()
    val albums by app.albumRepository.albums.collectAsStateWithLifecycle(initialValue = emptyList())
    val playlists by app.playlistRepository.playlists.collectAsStateWithLifecycle(initialValue = emptyList())
    val revision by manager.overrides.collectAsStateWithLifecycle()
    val exceptions = remember(albums, playlists, revision) {
        (albums.map { "album:${it.id}" to "专辑 · ${it.title}" } +
            playlists.map { "playlist:${it.id}" to "歌单 · ${it.name}" })
            .mapNotNull { (key, label) -> manager.overrideFor(key)?.let { Triple(key, label, it) } }
    }
    var dialog by rememberSaveable { mutableStateOf("") }
    val defaults = mapOf("专辑播放" to options.album, "歌单播放" to options.playlist, "其他播放" to options.other)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.Tune, "默认规则", "其他播放包括音乐库、歌手与搜索结果")
            defaults.forEach { (name, mode) ->
                BiliGroupItem(name, subtitle = mode.label, onClick = { dialog = name })
            }
        }
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.LibraryMusic, "单独设置", "在专辑或歌单的更多菜单添加，点按可恢复跟随全局")
            if (exceptions.isEmpty()) BiliGroupItem("暂无单独设置")
            exceptions.forEach { (key, label, mode) ->
                BiliGroupItem(label, subtitle = mode.label, onClick = { dialog = key })
            }
        }
    }
    val current = defaults[dialog]
    if (current != null) ModeDialog(dialog, current, false, { dialog = "" }) { mode ->
        if (mode != null) manager.update(when (dialog) {
            "专辑播放" -> options.copy(album = mode)
            "歌单播放" -> options.copy(playlist = mode)
            else -> options.copy(other = mode)
        })
    } else if (dialog.isNotEmpty()) LoudnessOverride(dialog) { dialog = "" }
}

@Composable
private fun Advanced(manager: Normalization, options: Options, logs: () -> Unit) {
    BiliGroup {
        BiliGroupHeader(Icons.Rounded.Tune, "增益与峰值保护", "对已分析的音频生效。峰值限制可能使响度低于目标。")
        NumberSetting("目标响度", options.target, -23..-12, "LUFS") { manager.update(options.copy(target = it)) }
        NumberSetting("最大自动提升", options.maxBoost, 0..12, "dB") { manager.update(options.copy(maxBoost = it)) }
        NumberSetting("峰值上限", options.peakLimit, -3..-1, "dBTP") { manager.update(options.copy(peakLimit = it)) }
        Toggle("整组未完成时暂用逐曲归一", options.fallbackTrack,
            "只调整已分析的歌曲，可能改变曲目间强弱关系。未分析的歌曲始终按原始音量播放。") {
            manager.update(options.copy(fallbackTrack = it))
        }
        BiliNavigationRow("诊断日志", logs, subtitle = "查看 [Loudness] 播放增益与输出电平")
        BiliGroupItem("恢复本页默认值", subtitle = "−16 LUFS · 最多提升 12 dB · 峰值 −1 dBTP · 关闭逐曲回退",
            onClick = { manager.update(options.copy(target = -16, maxBoost = 12, peakLimit = -1, fallbackTrack = false)) })
    }
}

@Composable
private fun NumberSetting(title: String, value: Int, range: IntRange, unit: String, apply: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    BiliGroupItem(title, subtitle = "$value $unit", onClick = { open = true })
    if (open) Choices(title, { open = false }) {
        for (n in range) Choice("$n $unit", n == value) { apply(n); open = false }
    }
}

private fun ScanState.status(o: Options) = when {
    !o.enabled -> "归一化已关闭"
    !o.auto -> "已暂停"
    waiting != null -> waiting
    scanning -> "分析中"
    failed > 0 -> "部分未完成"
    total == 0 -> "暂无可分析文件"
    else -> "已完成"
}

@Composable
private fun Tasks(manager: Normalization, o: Options) {
    val scan by manager.scan.collectAsStateWithLifecycle()
    var action by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.GraphicEq, scan.status(o), scan.current ?: "仅统计选定范围内可读取的文件")
            Text("${scan.done} / ${scan.total} 首", style = MaterialTheme.typography.headlineMedium)
            LinearProgressIndicator(progress = { scan.done.toFloat() / scan.total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md))
            if (scan.scanning) Text(scan.minutes?.let { "约剩 $it 分钟" } ?: "正在估算剩余时间")
            if (scan.failed > 0) Text("${scan.failed} 首失败或不完整，可在资料库查看")
            BiliGroupItem(if (scan.scanning) "暂停分析" else "扫描并补全",
                subtitle = if (scan.scanning) "保留已完成项" else "开启归一化和自动分析，重试失败项",
                onClick = { if (scan.scanning) manager.pause() else manager.start() })
        }
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.Tune, "分析范围与条件")
            Toggle("自动分析", o.auto, "开启归一化时扫描新增的可用音频") { manager.update(o.copy(auto = it)) }
            Toggle("本地音乐", o.local, "已授权的本地文件") { manager.update(o.copy(local = it)) }
            Toggle("已缓存音乐", o.cache, "完整下载的分 P 音频") { manager.update(o.copy(cache = it)) }
            Toggle("仅充电时扫描", o.chargingOnly, "拔掉电源后等待") { manager.update(o.copy(chargingOnly = it)) }
            Toggle("播放时暂停扫描", o.pausePlaying, "优先保障播放") { manager.update(o.copy(pausePlaying = it)) }
            Toggle("在线播放时积累", o.online, "独立于离线扫描，不额外下载") { manager.update(o.copy(online = it)) }
        }
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.Storage, "分析文件", Formatter.formatFileSize(LocalContext.current, scan.bytes))
            BiliGroupItem("重新分析", subtitle = "清空全部结果，重新扫描选定范围", onClick = { action = "重新分析" })
            BiliGroupItem("清理响度数据", subtitle = "保留音乐文件和缓存", onClick = { action = "清理响度数据" })
        }
    }
    if (action.isNotEmpty()) {
        val restart = action == "重新分析"
        ConfirmAnalysis(action, if (restart) "删除所有分析记录（包括在线积累），开启归一化并重新扫描选定范围。"
            else "清空所有分析记录，暂停自动分析和在线积累。当前队列已应用的增益不变。",
            { action = "" }) { manager.clear(restart = restart) }
    }
}

@Composable
internal fun ConfirmAnalysis(title: String, message: String, close: () -> Unit, apply: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("$title？") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { apply(); close() }) { Text("确认") } },
        dismissButton = { TextButton(onClick = close) { Text("取消") } })
}
