package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.loudness.Mode
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

@Composable
internal fun LoudnessCard(onClick: () -> Unit) {
    val manager = rememberAppContainer().normalization
    val options by manager.options.collectAsStateWithLifecycle()
    val scan by manager.scan.collectAsStateWithLifecycle()
    val subtitle = when {
        !options.enabled -> "已关闭 · 原始音量"
        scan.scanning -> "${options.target} LUFS · 已分析 ${scan.done}/${scan.total} 首"
        else -> "${options.target} LUFS · 播放策略与分析任务"
    }
    BiliGroup {
        BiliNavigationRow("响度管理", onClick, subtitle = subtitle, icon = Icons.Rounded.GraphicEq)
    }
}

@Composable
internal fun Toggle(title: String, checked: Boolean, subtitle: String, change: (Boolean) -> Unit) {
    BiliGroupItem(title = title, subtitle = subtitle, onClick = { change(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = change) })
}

@Composable
internal fun LoudnessOverride(key: String, close: () -> Unit) {
    val manager = rememberAppContainer().normalization
    ModeDialog("响度归一化", manager.overrideFor(key), true, close) { manager.setOverride(key, it) }
}

@Composable
internal fun ModeDialog(title: String, current: Mode?, inherit: Boolean, close: () -> Unit, apply: (Mode?) -> Unit) {
    Choices(title, close) {
        if (inherit) Choice("跟随全局设置", current == null) { apply(null); close() }
        for (mode in Mode.entries) Choice(mode.label, current == mode) { apply(mode); close() }
        Text("整体归一保留曲目间强弱差异，未全部完成时按高级设置处理。逐曲归一独立调整每首歌。下次开始队列时生效，需开启全局归一化。",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun Choices(title: String, close: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { TextButton(onClick = close) { Text("取消") } })
}

@Composable
internal fun Choice(title: String, selected: Boolean, choose: () -> Unit) {
    BiliGroupItem(title = title, onClick = choose, trailing = { RadioButton(selected, onClick = null) })
}
