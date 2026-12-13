package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.player.TrackTrim

@Composable
internal fun NowPlayingOptionsMenu(
    enabled: Boolean,
    trackUid: String?,
    trimLevel: Int,
    audioSource: PlaybackAudioSource?,
    isLocalAlbum: Boolean,
    onTrim: (Int) -> Unit,
    onSwitchAudioSource: (PlaybackAudioSource) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var showingTrimLevels by remember(trackUid, open) { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) open = false
    }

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
            if (showingTrimLevels && trackUid != null) {
                DropdownMenuItem(
                    text = { Text("返回播放选项") },
                    onClick = { showingTrimLevels = false },
                )
                val status by com.wonderlandkid.biliaudio.ui.rememberAppContainer().normalization.now.collectAsStateWithLifecycle()
                Text(status, modifier = Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                for (level in TrackTrim.MaxLevel downTo -TrackTrim.MaxLevel) {
                    PlaybackOption(TrackTrim.gainLabel(level), level == trimLevel) {
                        onTrim(level)
                        open = false
                    }
                }
            } else {
                if (trackUid != null) {
                    DropdownMenuItem(
                        text = { Text("本曲音量微调 · ${TrackTrim.gainLabel(trimLevel)}") },
                        onClick = { showingTrimLevels = true },
                    )
                }
                if (isLocalAlbum) {
                    Text(
                        "播放来源 · 本地文件",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
