package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.player.RelayMode
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.Spacing

@Composable
internal fun AlbumRelaySheet(onDismiss: () -> Unit) {
    val relay = rememberAppContainer().playbackEngine.relay
    val options by relay.settings.collectAsStateWithLifecycle()
    BiliBottomSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            BiliGroupHeader(Icons.AutoMirrored.Rounded.QueueMusic, "专辑接力",
                "顺序或随机播完专辑后，按曲序播放下一张。歌单和循环播放不接力。")
            BiliChoiceButtons(RelayMode.entries.map { it.label }, options.mode.ordinal,
                { relay.configure(options.copy(mode = RelayMode.entries[it])) })
            if (options.mode != RelayMode.OFF) {
                BiliGroupItem(title = "仅限本地和完整缓存",
                    onClick = { relay.configure(options.copy(offlineOnly = !options.offlineOnly)) },
                    trailing = { Switch(options.offlineOnly, null) })
                BiliGroupItem(title = "避开近三天听过的专辑", subtitle = "没有符合条件的专辑时停止",
                    onClick = { relay.configure(options.copy(avoidRecent = !options.avoidRecent)) },
                    trailing = { Switch(options.avoidRecent, null) })
                BiliGroupSectionTitle("连续接力上限")
                val limits = listOf(0, 1, 3, 5)
                BiliChoiceButtons(limits.map { if (it == 0) "不限" else "${it}张" }, limits.indexOf(options.limit),
                    { relay.configure(options.copy(limit = limits[it])) })
            }
        }
    }
}
