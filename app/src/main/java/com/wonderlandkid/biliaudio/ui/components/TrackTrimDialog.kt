package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.wonderlandkid.biliaudio.player.TrackTrim
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 七档相对音量微调对话框，供「全库」与「整张专辑」批量入口共用，保证滑杆步数与可访问性语义一致。
 * 文案由调用方给出影响范围与覆盖说明。
 */
@Composable
internal fun TrackTrimDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    val slider = remember {
        val limit = TrackTrim.MaxLevel.toFloat()
        SliderState(value = 0f, steps = TrackTrim.MaxLevel * 2 - 1, trackRange = -limit..limit)
    }
    val gainLabel = TrackTrim.gainLabel(slider.value.roundToInt())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(description)
                Text(gainLabel, style = MaterialTheme.typography.titleMedium)
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    modifier = Modifier.semantics { stateDescription = gainLabel },
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(onClick = { onApply(slider.value.roundToInt()) }) { Text(confirmLabel) }
        },
    )
}
