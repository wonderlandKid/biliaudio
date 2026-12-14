package com.wonderlandkid.biliaudio.ui.settings

import android.text.format.Formatter
import com.wonderlandkid.biliaudio.data.model.isLocal
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.loudness.*
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.template.BiliDetailScaffold
import com.wonderlandkid.biliaudio.ui.theme.BiliLayout
import com.wonderlandkid.biliaudio.ui.theme.Spacing

internal enum class LoudnessPage(val title: String) {
    Home("响度管理"), Policy("播放策略"), Library("响度资料库"), Tasks("分析任务"), Advanced("高级设置");
    val route get() = "loudness/${name.lowercase()}"
}

@Composable
internal fun LoudnessScreen(page: LoudnessPage, onBack: () -> Unit, open: (LoudnessPage) -> Unit, logs: () -> Unit) {
    val manager = rememberAppContainer().normalization
    val options by manager.options.collectAsStateWithLifecycle()
    if (page == LoudnessPage.Library || page == LoudnessPage.Tasks) {
        ManualScanDialog(manager)
    }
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
        TargetLoudnessButtons(options.target) { db ->
            manager.update(options.copy(target = db))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TargetLoudnessButtons(target: Int, onSelect: (Int) -> Unit) {
    val choices = listOf(-18 to "柔和", -16 to "标准", -14 to "响亮")
    ButtonGroup(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BiliLayout.groupItemHorizontal)
            .padding(top = Spacing.xs, bottom = Spacing.sm)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(menuState = it) },
    ) {
        choices.forEachIndexed { index, (db, label) ->
            customItem(
                buttonGroupContent = {
                    val interaction = remember { MutableInteractionSource() }
                    ToggleButton(
                        checked = target == db,
                        onCheckedChange = { if (it) onSelect(db) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        interactionSource = interaction,
                        modifier = Modifier
                            .animateWidth(interactionSource = interaction, compressionLimit = Spacing.sm)
                            .semantics { role = Role.RadioButton },
                    ) {
                        Text("$label $db", maxLines = 1, softWrap = false)
                    }
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text("$label $db LUFS") },
                        enabled = target != db,
                        onClick = {
                            menu.dismiss()
                            onSelect(db)
                        },
                    )
                },
            )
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
            subtitle = "全库已分析 ${rows.count { it.complete }} / ${rows.size} 首")
        BiliNavigationRow("分析任务", { open(LoudnessPage.Tasks) }, icon = Icons.Rounded.GraphicEq,
            subtitle = "离线可分析 ${scan.total} 首 · 剩余 ${scan.total - scan.done} 首")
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
    cancelled -> "本轮已取消"
    waiting != null -> waiting
    scanning -> "分析中"
    !o.local && !o.cache -> "未选择分析范围"
    !o.enabled -> "归一化已关闭"
    !o.auto -> "自动分析已关闭"
    failed > 0 -> "部分未完成"
    total == 0 -> "暂无可分析文件"
    done < total -> "待分析"
    else -> "已完成"
}

@Composable
internal fun ScanControls(manager: Normalization, o: Options) {
    val scan by manager.scan.collectAsStateWithLifecycle()
    val selected = o.local || o.cache
    BiliGroup {
        val file = scan.current?.let { album ->
            scan.filePercent?.let { "$album · 本轮进度 $it%" } ?: "$album · 准备解码"
        }
        BiliGroupHeader(Icons.Rounded.GraphicEq, scan.status(o), file ?: "仅统计选定范围内可读取的本地和缓存音频")
        Text("离线已完成 ${scan.done} / ${scan.total} 首", style = MaterialTheme.typography.headlineMedium)
        LinearProgressIndicator(progress = { scan.done.toFloat() / scan.total.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md))
        if (scan.scanning && scan.waiting == null) {
            Text(scan.minutes?.let { "约剩 $it 分钟" } ?: "整轨文件解码结束后更新首数")
        }
        if (scan.failed > 0) Text("${scan.failed} 首失败或不完整，可在资料库查看")
        val playback = rememberAppContainer().playbackController
        BiliGroupItem("立即分析",
            subtitle = if (selected) "暂停音乐，保持亮屏补扫本地和缓存，允许使用电池"
                else "请在分析任务中选择本地或缓存音频",
            enabled = selected, onClick = {
                if (playback.state.value.showPause) playback.pause()
                manager.scanOnce()
            })
        if (scan.scanning) BiliGroupItem("暂停分析",
            subtitle = "保留已完成项，关闭自动分析", onClick = manager::pause)
    }
}

@Composable
private fun ManualScanDialog(manager: Normalization) {
    val state by manager.manualScan.collectAsStateWithLifecycle()
    if (state == ManualScan.Idle) return
    val scan by manager.scan.collectAsStateWithLifecycle()
    val finished = state == ManualScan.Finished
    AlertDialog(
        onDismissRequest = manager::closeManualScan,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(when {
            !finished -> "正在分析响度"
            scan.waiting != null -> "分析异常"
            scan.failed > 0 -> "部分未完成"
            scan.total == 0 -> "暂无可分析文件"
            else -> "分析完成"
        }) },
        text = {
            val view = LocalView.current
            DisposableEffect(view, finished) {
                val previous = view.keepScreenOn
                if (!finished) view.keepScreenOn = true
                onDispose { view.keepScreenOn = previous }
            }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (state == ManualScan.Preparing) {
                    Text("正在检查本地文件和离线缓存…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text("已完成 ${scan.done} / ${scan.total} 首")
                    LinearProgressIndicator(progress = { scan.done.toFloat() / scan.total.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth())
                    scan.current?.let { Text(it) }
                    scan.filePercent?.let { Text("本轮分析进度 $it% · 按音频时长估算") }
                    scan.waiting?.let { Text(it) }
                    if (scan.failed > 0) Text("${scan.failed} 首失败或不完整，可在资料库筛选查看")
                }
                if (!finished) Text("请停留在此页面，取消后保留已完成的结果。")
            }
        },
        confirmButton = {
            TextButton(onClick = manager::closeManualScan) { Text(if (finished) "完成" else "取消分析") }
        },
    )
}

@Composable
private fun Tasks(manager: Normalization, o: Options) {
    val scan by manager.scan.collectAsStateWithLifecycle()
    var action by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        ScanControls(manager, o)
        val rows by manager.rows.collectAsStateWithLifecycle()
        val local = rows.count { it.song.album.isLocal && it.source != null }
        val cached = rows.count { !it.song.album.isLocal && it.source != null }
        val unavailable = rows.count { it.song.album.isLocal && it.source == null }
        val online = rows.size - local - cached - unavailable
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.LibraryMusic, "全库共 ${rows.size} 首", "本轮仅处理已选范围内可读取的音频")
            BiliGroupItem("本地音乐 $local 首 · 已缓存 $cached 首",
                subtitle = "未纳入本轮 ${(local + cached - scan.total).coerceAtLeast(0)} 首")
            BiliGroupItem("无可用缓存 $online 首", subtitle = "可在播放时积累响度，立即分析不会下载音频")
            if (unavailable > 0) BiliGroupItem("本地文件不可用 $unavailable 首", subtitle = "请检查文件位置和读取权限")
        }
        BiliGroup {
            BiliGroupHeader(Icons.Rounded.Tune, "分析范围与条件")
            Toggle("自动分析", o.auto, "归一化开启时，应用启动、曲库或缓存变化会触发补扫。无需播放，退出进程后停止。") { manager.update(o.copy(auto = it)) }
            Toggle("本地音乐", o.local, "已授权的本地文件") { manager.update(o.copy(local = it)) }
            Toggle("已缓存音乐", o.cache, "完整下载的分 P 音频") { manager.update(o.copy(cache = it)) }
            Toggle("仅充电时自动扫描", o.chargingOnly, "拔掉电源后等待") { manager.update(o.copy(chargingOnly = it)) }
            Toggle("播放时暂停自动扫描", o.pausePlaying, "优先保障播放") { manager.update(o.copy(pausePlaying = it)) }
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
