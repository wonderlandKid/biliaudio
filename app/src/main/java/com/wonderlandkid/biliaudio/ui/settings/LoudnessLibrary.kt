package com.wonderlandkid.biliaudio.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.player.loudness.*
import com.wonderlandkid.biliaudio.ui.components.*
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.EntranceTracker
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.ui.theme.rememberListEntranceModifier
import kotlin.math.log10
import kotlinx.coroutines.flow.*

private fun Double?.lufs() = this?.takeIf { it.isFinite() }?.let { "${it.dbText()} LUFS" } ?: "暂无有效响度"
private fun Double.db() = (if (this > 0) "+" else "") + dbText() + " dB"
private fun String.sourceLabel(): String {
    val type = when (substringBefore('/')) {
        "local" -> "本地文件"
        "cache" -> "离线缓存"
        "online" -> "在线音频"
        else -> "来源未知"
    }
    val quality = substringAfter('/', "")
    return type + when (quality) {
        com.wonderlandkid.biliaudio.data.model.STANDARD_FLAC_ID.toString() -> " · 标准无损"
        "30251" -> " · Hi-Res"
        "" -> ""
        else -> " · 音轨 $quality"
    }
}

@Composable
internal fun CurrentCard() {
    val app = rememberAppContainer()
    val output by app.normalization.output.collectAsStateWithLifecycle()
    val current by remember(app) {
        app.playbackController.state.map { it.currentTrack }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val info = output?.takeIf { it.song.track.id == current?.id && it.song.album.id == current?.albumId }
    var details by rememberSaveable { mutableStateOf(false) }
    val trim by app.playbackEngine.outputTrim.state.collectAsStateWithLifecycle()
    var adjust by rememberSaveable { mutableStateOf(false) }
    BiliGroup {
        BiliGroupHeader(Icons.Rounded.GraphicEq, "当前播放", current?.title ?: "暂无播放曲目")
        if (info != null) {
            BiliNavigationRow("归一增益 ${info.applied.db()}", { details = true }, leading = optionIcon(Icons.Rounded.Equalizer),
                subtitle = "${info.status()} · ${info.source.sourceLabel()}")
        } else if (current != null) BiliGroupItem("等待音频开始播放")
        BiliNavigationRow("音量微调", { adjust = true }, leading = optionIcon(Icons.Rounded.Tune),
            subtitle = trim.output.label, detail = trim.db.db())
    }
    if (details) CurrentLoudnessSheet { details = false }
    if (adjust) OutputTrimSheet { adjust = false }
}

private fun OutputInfo.status() = when (reason) {
    "active" -> if (plan?.fallback == true) "整组未就绪 · 暂用逐曲归一" else mode.label
    "groupUnavailable" -> "整组未就绪或音质已变化 · 未归一"
    "off" -> "归一化已关闭"
    "unsupported" -> "不支持的音频格式"
    "silent" -> "无有效响度"
    "incomplete" -> "等待完整分析 · 未归一"
    else -> "暂无分析结果 · 未归一"
}

@Composable
internal fun CurrentLoudnessSheet(close: () -> Unit) {
    val app = rememberAppContainer()
    val output by app.normalization.output.collectAsStateWithLifecycle()
    val track by remember(app) {
        app.playbackController.state.map { it.currentTrack }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    BiliBottomSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.lg)) {
            val info = output?.takeIf { it.song.track.id == track?.id && it.song.album.id == track?.albumId }
            BiliGroupHeader(Icons.Rounded.GraphicEq, track?.title ?: "本曲响度", info?.source?.sourceLabel())
            if (info == null) Text("等待播放开始") else {
                Text(info.status(), style = MaterialTheme.typography.titleMedium)
                Reading("归一增益", info.applied.db())
                val plan = info.plan
                if (plan != null) {
                    Reading("原始响度", plan.track?.lufs.lufs())
                    if (info.reason == "active") {
                        GainDetails(plan.settings, plan.measurement, plan.track)
                    } else {
                        val rows by app.normalization.rows.collectAsStateWithLifecycle()
                        val row = rows.find { it.key == plan.key }
                        if (row != null) Reading("本曲分析进度", "${row.percent}%")
                        Text("完成分析后重新开始播放队列，当前曲目不会中途改变增益。")
                    }
                }
            }
        }
    }
}

@Composable
private fun Reading(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Spacing.sm), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun GainDetails(o: Options, reference: Measurement?, track: Measurement?) {
    if (reference == null || !reference.lufs.isFinite() || reference.peak <= 0) return
    val peak = 20 * log10(reference.peak)
    val wanted = o.target - reference.lufs
    val gain = reference.gain(o.target, o.maxBoost, o.peakLimit)
    Reading("目标响度", "${o.target} LUFS")
    Reading("计算参考", reference.lufs.lufs())
    Reading("参考峰值", "${peak.dbText()} dBTP")
    Reading("理论增益", wanted.db())
    Reading("峰值允许增益", (o.peakLimit - peak).db())
    Reading("计算增益", gain.db())
    Reading("预计本曲输出", track?.lufs?.plus(gain).lufs())
    if (gain < wanted) Text(if (o.peakLimit - peak <= o.maxBoost) "已触发峰值保护" else "已达到最大自动提升",
        color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun LoudnessLibrary(manager: Normalization, o: Options, modifier: Modifier) {
    val rows by manager.rows.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val filters = listOf("全部", "已完成", "未完成", "失败")
    var filter by rememberSaveable { mutableStateOf(filters.first()) }
    val tracker = remember(filter) { EntranceTracker() }
    var artist by rememberSaveable { mutableStateOf<String?>(null) }
    var album by rememberSaveable { mutableStateOf<Long?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val grouped = remember(rows, query, filter) {
        rows.filter { row ->
            val s = row.song
            (query.isBlank() || listOf(s.track.title, s.album.title, s.album.artist).any { it.contains(query.trim(), true) }) &&
                when (filter) {
                    "已完成" -> row.complete
                    "未完成" -> !row.complete
                    "失败" -> row.failed
                    else -> true
                }
        }.groupBy { it.song.album.artist }.toSortedMap()
    }
    LazyColumn(modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        item("overview") {
            val local = rows.count { it.song.album.isLocal && it.complete }
            val cache = rows.count { !it.song.album.isLocal && it.source != null && it.complete }
            val done = rows.count { it.complete }
            BiliGroupHeader(Icons.Rounded.GraphicEq, "已分析 $done / ${rows.size} 首",
                "本地 $local · 缓存 $cache · 在线 ${done - local - cache}")
        }
        item("scan") { ScanControls(manager, o) }
        item("search") { SearchField(query, { query = it }, modifier = Modifier.fillMaxWidth()) }
        item("filters") {
            BiliChoiceButtons(filters, filters.indexOf(filter), { filter = filters[it] })
        }
        if (grouped.isEmpty()) item("empty") {
            Text(if (rows.isEmpty()) "暂无可分析歌曲" else "没有符合条件的歌曲",
                modifier = rememberListEntranceModifier(0, tracker))
        }
        var order = 0
        grouped.forEach { (name, tracks) ->
            val artistOrder = order++
            val expanded = artist == name || query.isNotBlank()
            item("artist:$name", contentType = "artist") {
                BiliGroupItem(name.ifBlank { "未知艺术家" }, leading = optionIcon(Icons.Rounded.Person), subtitle = "${tracks.size} 首",
                    modifier = rememberListEntranceModifier(artistOrder, tracker, 8),
                    trailing = { if (query.isBlank()) Text(if (expanded) "收起" else "展开") },
                    onClick = if (query.isBlank()) ({ artist = if (expanded) null else name; album = null }) else null)
            }
            if (expanded) tracks.groupBy { it.song.album.id }.forEach albums@{ (id, songs) ->
                val visible = album == id || query.isNotBlank()
                val albumOrder = order++
                item("album:$id", contentType = "album") {
                    val keys = if (visible && filter == "全部" && query.isBlank() && songs.all { it.complete })
                        songs.mapNotNull { it.key } else emptyList()
                    val reference by produceState<Measurement?>(null, keys) {
                        value = if (keys.isEmpty()) null else manager.albumMeasurement(keys)
                    }
                    val extra = reference?.let { " · 专辑 ${it.lufs.lufs()}" }.orEmpty()
                    BiliGroupItem(songs.first().song.album.title, leading = optionIcon(Icons.Rounded.Album), subtitle = "完成 ${songs.count { it.complete }}/${songs.size}$extra",
                        modifier = rememberListEntranceModifier(albumOrder, tracker, 8),
                        trailing = { if (query.isBlank()) Text(if (visible) "收起" else "展开") },
                        onClick = if (query.isBlank()) ({ album = if (visible) null else id }) else null)
                }
                if (!visible) return@albums
                val songOrder = order
                order += songs.size
                itemsIndexed(songs.sortedBy { it.song.track.index }, key = { _, row -> row.song.id }, contentType = { _, _ -> "song" }) { index, row ->
                    BiliNavigationRow(row.song.track.title, { selected = row.song.id }, leading = optionIcon(Icons.Rounded.MusicNote),
                        subtitle = row.summary(), modifier = rememberListEntranceModifier(songOrder + index, tracker, 8).padding(start = Spacing.lg))
                }
            }
        }
    }
    rows.find { it.song.id == selected }?.let { row ->
        AnalysisSheet(row, o, { selected = null }) { restart -> manager.clear(row.song, restart) }
    }
}

private fun AnalysisRow.summary() = when {
    failed && percent > 0 -> "已覆盖 $percent% · 音频片段不完整"
    failed -> "分析未完成 · 请检查文件或授权"
    complete -> measurement?.lufs.lufs()
    source == null -> "等待在线积累 · $percent%"
    else -> "待分析 · $percent%"
}

@Composable
private fun AnalysisSheet(row: AnalysisRow, o: Options, close: () -> Unit, clear: (Boolean) -> Unit) {
    var action by remember { mutableStateOf("") }
    BiliBottomSheet(close) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Spacing.lg)) {
            val source = when {
                row.song.album.isLocal -> "local"
                row.source != null -> "cache"
                else -> "online"
            }
            BiliGroupHeader(Icons.Rounded.GraphicEq, row.song.track.title, row.song.album.title)
            Reading("音频来源", (source + "/" + row.quality?.toIntOrNull().let { it ?: "" }).sourceLabel())
            Reading("分析覆盖", "${row.percent}%")
            Reading("原始响度", row.summary())
            if (row.complete) {
                Text("逐曲归一预览 · 实际播放按队列策略计算", style = MaterialTheme.typography.labelLarge)
                GainDetails(o, row.measurement, row.measurement)
            }
            if (row.eligible(o)) BiliOptionRow("重新分析本曲", Icons.Rounded.Refresh, onClick = { action = "重新分析本曲" })
            if (row.percent > 0) BiliOptionRow("清除本曲分析", Icons.Rounded.DeleteOutline, onClick = { action = "清除本曲分析" })
        }
    }
    if (action.isNotEmpty()) {
        val restart = action == "重新分析本曲"
        ConfirmAnalysis(action, if (restart) "清除本曲全部音质的分析记录，启用自动归一化并重新扫描。"
            else "清除本曲全部音质的记录，保留音频。本次启动期间跳过自动扫描，可手动补全或在线播放积累。",
            { action = ""; close() }) { clear(restart) }
    }
}
