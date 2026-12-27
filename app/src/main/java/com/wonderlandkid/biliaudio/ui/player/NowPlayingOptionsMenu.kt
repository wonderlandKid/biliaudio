package com.wonderlandkid.biliaudio.ui.player
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource

@Composable
internal fun NowPlayingOptionsMenu(
    enabled: Boolean,
    audioSource: PlaybackAudioSource?,
    isLocalAlbum: Boolean,
    onSwitchAudioSource: (PlaybackAudioSource) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var relay by remember(enabled) { mutableStateOf(false) }
    if (relay) com.wonderlandkid.biliaudio.ui.settings.AlbumRelaySheet { relay = false }
    var details by remember(enabled) { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) open = false
    }

    if (details) com.wonderlandkid.biliaudio.ui.settings.CurrentLoudnessSheet { details = false }
    Box {
        IconButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = if (enabled) Modifier else Modifier.semantics { hideFromAccessibility() },
        ) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = "更多播放选项",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        DropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
        ) {
            DropdownMenuItem(
                text = { Text("本曲响度") },
                onClick = { open = false; details = true },
            )
            DropdownMenuItem(text = { Text("专辑接力") }, onClick = { open = false; relay = true })
            if (isLocalAlbum) {
                PlaybackOption(label = "本地文件", active = true) { open = false }
            } else {
                for (source in PlaybackAudioSource.entries) {
                    PlaybackOption(source.label, source == audioSource) {
                        open = false
                        onSwitchAudioSource(source)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackOption(label: String, active: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        modifier = Modifier.semantics { selected = active },
        trailingIcon = if (active) {
            { Icon(Icons.Rounded.Check, contentDescription = null) }
        } else null,
        onClick = onClick,
    )
}
