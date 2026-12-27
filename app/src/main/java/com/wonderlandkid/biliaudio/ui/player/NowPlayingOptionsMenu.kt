package com.wonderlandkid.biliaudio.ui.player
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.ui.components.BiliActionMenuItem
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

@Composable
internal fun NowPlayingOptionsMenu(
    enabled: Boolean,
    audioSource: PlaybackAudioSource?,
    isLocalAlbum: Boolean,
    onSwitchAudioSource: (PlaybackAudioSource) -> Unit,
) {
    val app = rememberAppContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var details by remember(enabled) { mutableStateOf(false) }
    var actionSong by remember { mutableStateOf<TrackWithAlbum?>(null) }
    LaunchedEffect(enabled) {
        if (!enabled) open = false
    }

    if (details) com.wonderlandkid.biliaudio.ui.settings.CurrentLoudnessSheet { details = false }
    actionSong?.let { song ->
        MusicActions(song = song, onDismiss = { actionSong = null })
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
            DropdownMenuItem(
                text = { Text("本曲响度") },
                onClick = { open = false; details = true },
            )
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
            HorizontalDivider()
            BiliActionMenuItem(
                label = "添加到队列或歌单",
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                enabled = enabled,
                onClick = {
                    open = false
                    val entry = app.playbackController.state.value.currentEntry
                    scope.launch {
                        val album = entry?.let { app.albumRepository.getAlbum(it.albumId) }
                        if (album != null) actionSong = TrackWithAlbum(entry.track, album)
                        else Toast.makeText(context, "当前歌曲已失效", Toast.LENGTH_SHORT).show()
                    }
                },
            )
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
