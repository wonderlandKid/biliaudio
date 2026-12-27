package com.wonderlandkid.biliaudio.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.rememberAppContainer

/** 跨搜索结果保留选择，批量添加按用户勾选顺序，不推断为整张专辑。 */
@Stable
internal class SongSelection {
    private val songs = mutableStateListOf<TrackWithAlbum>()
    val active get() = songs.isNotEmpty()
    fun clear() = songs.clear()
    fun checked(uid: String): Boolean? = if (active) songs.any { it.track.uid == uid } else null
    fun toggle(song: TrackWithAlbum) {
        val index = songs.indexOfFirst { it.track.uid == song.track.uid }
        if (index < 0) songs.add(song) else songs.removeAt(index)
    }

    @Composable
    fun Toolbar() {
        if (!active) return
        var destination by remember { mutableStateOf<MusicAction?>(null) }
        BackHandler { clear() }
        Row(Modifier.fillMaxWidth().padding(end = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::clear) { Icon(Icons.Rounded.Close, "取消多选") }
            Text("已选 ${songs.size} 首", Modifier.weight(1f))
            TextButton({ destination = MusicAction.Pick }) { Text("队列") }
            TextButton({ destination = MusicAction.Lists }) { Text("加入歌单") }
        }
        destination?.let {
            MusicSheet(rememberAppContainer().playbackController,
                initial = it, selected = songs.toList(), onDismiss = { destination = null }, onSuccess = ::clear)
        }
    }
}
