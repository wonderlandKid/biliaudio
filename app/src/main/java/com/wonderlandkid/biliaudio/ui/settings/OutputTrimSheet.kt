package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.OutputType
import com.wonderlandkid.biliaudio.player.Trim
import com.wonderlandkid.biliaudio.ui.components.BiliBottomSheet
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.math.roundToInt

@Composable
internal fun OutputTrimSheet(close: () -> Unit) {
    val control = rememberAppContainer().playbackEngine.outputTrim
    val trim by control.state.collectAsStateWithLifecycle()
    LaunchedEffect(control) { control.refresh() }
    val colors = MaterialTheme.colorScheme
    val type = trim.output
    val icon = when (type) {
        OutputType.Wired -> Icons.Rounded.Headphones
        OutputType.Bluetooth -> Icons.Rounded.BluetoothAudio
        OutputType.Usb -> Icons.Rounded.Usb
        else -> Icons.Rounded.Speaker
    }
    BiliBottomSheet(close) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl, vertical = Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("音量微调", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { control.adjust(type, 0) }, enabled = trim.step != 0) { Text("重置") }
            }
            Spacer(Modifier.height(Spacing.md))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Icon(icon, null, Modifier.size(20.dp), tint = colors.primary)
                Text(type.label, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
            Text("${trim.db} dB", color = colors.primary, modifier = Modifier.padding(vertical = Spacing.sm),
                style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"))
            key(type) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    val step = trim.step
                    val range = Trim.range
                    FilledTonalIconButton({ control.adjust(type, step - 1) }, Modifier.size(48.dp), enabled = step > range.first) {
                        Icon(Icons.Rounded.Remove, "降低 0.5 dB")
                    }
                    val slider = rememberSliderState(step.toFloat(), range.last - range.first - 1,
                        range.first.toFloat()..range.last.toFloat())
                    slider.value = step.toFloat()
                    Slider(
                        state = slider,
                        onValueChange = { control.adjust(type, it.roundToInt()) },
                        modifier = Modifier.weight(1f).semantics {
                            contentDescription = "音量微调"
                            stateDescription = "${trim.db} dB"
                        },
                    )
                    FilledTonalIconButton({ control.adjust(type, step + 1) }, Modifier.size(48.dp), enabled = step < range.last) {
                        Icon(Icons.Rounded.Add, "提高 0.5 dB")
                    }
                }
            }
            Text("仅影响本应用，按输出类型自动记忆", Modifier.padding(vertical = Spacing.lg),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}
