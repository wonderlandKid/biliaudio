package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.wonderlandkid.biliaudio.player.loudness.Mode
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

@Composable
internal fun Toggle(icon: ImageVector, title: String, checked: Boolean, subtitle: String, change: (Boolean) -> Unit) {
    BiliOptionRow(title, icon, subtitle = subtitle, onClick = { change(!checked) },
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
        if (inherit) BiliOptionRow("跟随全局设置", Icons.Rounded.Settings, selected = current == null, onClick = { apply(null); close() })
        for (mode in Mode.entries) {
            val icon = when (mode) {
                Mode.OFF -> Icons.Rounded.PowerSettingsNew
                Mode.GROUP -> Icons.Rounded.LibraryMusic
                Mode.TRACK -> Icons.Rounded.MusicNote
            }
            BiliOptionRow(mode.label, icon, selected = current == mode, onClick = { apply(mode); close() })
        }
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
