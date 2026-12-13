package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.loudness.Mode
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

@Composable
internal fun LoudnessCard() {
    val manager = rememberAppContainer().normalization
    val options by manager.options.collectAsStateWithLifecycle()
    val scan by manager.scan.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf("") }
    BiliGroup {
        BiliGroupHeader(icon = Icons.Rounded.GraphicEq, title = "响度归一化", subtitle = "更改在下次开始播放队列时生效")
        Toggle("启用响度归一化", options.enabled, "保留个人微调，峰值过高时限制增益") {
            manager.update(options.copy(enabled = it))
        }
        if (options.enabled) {
            BiliGroupItem(title = "目标响度", subtitle = "${options.target} LUFS", onClick = { dialog = "目标响度" })
            for ((name, mode) in listOf("专辑播放" to options.album, "歌单播放" to options.playlist, "其他播放" to options.other)) {
                BiliGroupItem(title = name, subtitle = mode.label, onClick = { dialog = name })
            }
            Toggle("自动分析本地及缓存音乐", options.auto, "已分析 ${scan.done} / ${scan.total} 首") {
                manager.update(options.copy(auto = it))
            }
            Toggle("在线播放时积累响度数据", options.online, "不额外下载，完整分析后再应用") {
                manager.update(options.copy(online = it))
            }
            BiliGroupItem(title = if (scan.scanning) "暂停分析" else "分析全部可用音乐",
                subtitle = if (scan.scanning) "保留已完成的结果" else "开始扫描并开启自动分析",
                onClick = { if (scan.scanning) manager.pause() else manager.start() })
        }
        BiliGroupItem(title = "清理响度数据", subtitle = "保留音乐、离线缓存和个人微调", onClick = { dialog = "清理" })
    }
    val close = { dialog = "" }
    when (dialog) {
        "" -> Unit
        "清理" -> AlertDialog(onDismissRequest = close, title = { Text("清理响度数据？") },
            text = { Text("删除完整和未完成的分析结果，并关闭自动分析和在线播放积累。当前队列保留已应用的增益。") },
            confirmButton = { TextButton(onClick = { manager.clear(); close() }) { Text("清理") } },
            dismissButton = { TextButton(onClick = close) { Text("取消") } })
        "目标响度" -> Choices(dialog, close) {
            for ((db, label) in listOf(-18 to "柔和", -16 to "标准", -14 to "响亮")) {
                Choice("$label · $db LUFS", db == options.target) {
                    manager.update(options.copy(target = db))
                    close()
                }
            }
        }
        else -> ModeDialog(dialog, when (dialog) {
            "专辑播放" -> options.album
            "歌单播放" -> options.playlist
            else -> options.other
        }, false, close) { mode ->
            if (mode != null) manager.update(when (dialog) {
                "专辑播放" -> options.copy(album = mode)
                "歌单播放" -> options.copy(playlist = mode)
                else -> options.copy(other = mode)
            })
        }
    }
}

@Composable
private fun Toggle(title: String, checked: Boolean, subtitle: String, change: (Boolean) -> Unit) {
    BiliGroupItem(title = title, subtitle = subtitle, onClick = { change(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = change) })
}

@Composable
internal fun LoudnessOverride(key: String, close: () -> Unit) {
    val manager = rememberAppContainer().normalization
    ModeDialog("响度归一化", manager.overrideFor(key), true, close) { manager.setOverride(key, it) }
}

@Composable
private fun ModeDialog(title: String, current: Mode?, inherit: Boolean, close: () -> Unit, apply: (Mode?) -> Unit) {
    Choices(title, close) {
        if (inherit) Choice("跟随全局设置", current == null) { apply(null); close() }
        for (mode in Mode.entries) Choice(mode.label, current == mode) { apply(mode); close() }
        Text("整体归一等全部曲目完成分析后统一调整。逐曲归一独立调整每首歌。下次开始队列时生效，需开启全局归一化。",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Choices(title: String, close: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Column { content() } },
        confirmButton = { TextButton(onClick = close) { Text("取消") } })
}

@Composable
private fun Choice(title: String, selected: Boolean, choose: () -> Unit) {
    BiliGroupItem(title = title, onClick = choose, trailing = { RadioButton(selected, onClick = null) })
}
