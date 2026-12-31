package com.wonderlandkid.biliaudio.ui.player

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource
import com.wonderlandkid.biliaudio.player.QueueEntry
import com.wonderlandkid.biliaudio.ui.HiResAvailability
import com.wonderlandkid.biliaudio.ui.components.BiliActionMenuItem
import com.wonderlandkid.biliaudio.ui.components.MusicActions
import com.wonderlandkid.biliaudio.ui.probeHiRes
import com.wonderlandkid.biliaudio.ui.availability
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlinx.coroutines.launch

@Composable
internal fun NowPlayingOptionsMenu(
    enabled: Boolean,
    audioSource: PlaybackAudioSource?,
    entry: QueueEntry?,
    onSwitchAudioSource: (PlaybackAudioSource) -> Unit,
) {
    val app = rememberAppContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var details by remember(enabled) { mutableStateOf(false) }
    var trim by remember(enabled) { mutableStateOf(false) }
    var actionSong by remember { mutableStateOf<TrackWithAlbum?>(null) }
    LaunchedEffect(enabled) {
        if (!enabled) open = false
    }

    if (details) com.wonderlandkid.biliaudio.ui.settings.CurrentLoudnessSheet { details = false }
    if (trim) com.wonderlandkid.biliaudio.ui.settings.OutputTrimSheet { trim = false }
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
            BiliActionMenuItem(
                label = "本曲响度",
                icon = Icons.Rounded.GraphicEq,
                onClick = { open = false; details = true },
            )
            BiliActionMenuItem("音量微调", Icons.Rounded.Tune) { open = false; trim = true }
            if (entry?.isLocalAlbum == true) {
                BiliActionMenuItem("本地文件", Icons.Rounded.Folder, active = true) { open = false }
            } else {
                if (entry != null) androidx.compose.runtime.key(entry.albumId, entry.track.sourceCid) {
                    val availability by produceState(HiResAvailability.CHECKING) {
                        val album = app.albumRepository.getAlbum(entry.albumId)
                        val cid = entry.track.sourceCid
                        value = if (album == null) HiResAvailability.UNKNOWN
                            else app.streamResolver.probeHiRes(if (cid > 0) album.copy(cid = cid) else album).availability
                    }
                    Text(availability.label, Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                for (source in PlaybackAudioSource.entries) {
                    val icon = when (source) {
                        PlaybackAudioSource.LOCAL -> Icons.Rounded.OfflinePin
                        PlaybackAudioSource.ONLINE -> Icons.Rounded.CloudQueue
                    }
                    BiliActionMenuItem(source.label, icon, active = source == audioSource) {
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
