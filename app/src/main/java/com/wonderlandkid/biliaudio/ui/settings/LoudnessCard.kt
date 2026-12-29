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
    ModeDialog("响度归一化", manager.overrideFor(key), true, close, smart = key.startsWith("playlist:")) { manager.setOverride(key, it) }
}

@Composable
internal fun ModeDialog(
    title: String, current: Mode?, inherit: Boolean, close: () -> Unit,
    smart: Boolean, singles: Boolean = false, apply: (Mode?) -> Unit,
) {
    Choices(title, close) {
        if (inherit) BiliOptionRow("跟随全局设置", Icons.Rounded.Settings, selected = current == null, onClick = { apply(null); close() })
        for (mode in Mode.entries) {
            if (mode == Mode.SMART && !smart || mode == Mode.GROUP && singles) continue
            val icon = when (mode) {
                Mode.SMART -> Icons.Rounded.AutoAwesome
                Mode.OFF -> Icons.Rounded.PowerSettingsNew
                Mode.GROUP -> Icons.Rounded.LibraryMusic
                Mode.TRACK -> Icons.Rounded.MusicNote
            }
            BiliOptionRow(mode.label, icon, selected = current == mode, onClick = { apply(mode); close() })
        }
        if (smart) Text("智能归一按曲库原序识别连续的完整专辑，其余按散曲处理。选择整体归一时，整个列表共用一份增益。",
            style = MaterialTheme.typography.bodySmall)
        Text("整体归一保留曲间强弱，逐曲归一独立调整每首歌。需开启全局归一化，下次开始队列时生效。",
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
