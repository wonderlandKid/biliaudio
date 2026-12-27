package com.wonderlandkid.biliaudio.player

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class RelayMode(val label: String) {
    OFF("关闭"), ARTIST("同艺术家"), SMART("智能"), RANDOM("随机")
}

internal data class RelaySettings(
    val mode: RelayMode = RelayMode.OFF,
    val offlineOnly: Boolean = false,
    val avoidRecent: Boolean = true,
    val limit: Int = 0,
)

internal fun PlaybackState.relayOrigin(): Long? = currentAlbumId?.takeIf {
    queueKey == "album:$it" && previewOwner == null && repeatMode == RepeatMode.OFF
}

internal fun List<QueueSummary>.unfinishedAlbums() = filter {
    it.isAlbum && !it.active && !it.completed && (it.positionMs > 0 || it.entry.track.index > 0)
}.mapTo(hashSetOf()) { it.entry.albumId }

/** 预告与自动切换共用一个可取消任务。用户的播放命令始终优先。 */
internal class AlbumRelay(
    context: Context,
    scope: CoroutineScope,
    private val discovery: AlbumDiscovery,
    private val loader: QueueLoader,
    private val sessions: StateFlow<List<QueueSummary>>,
    private val start: (PlaybackQueue, Boolean) -> Unit,
) {
    private val prefs = context.getSharedPreferences("album_relay", Context.MODE_PRIVATE)
    val settings = MutableStateFlow(RelaySettings(
        RelayMode.entries.firstOrNull { it.name == prefs.getString("mode", "") } ?: RelayMode.OFF,
        prefs.getBoolean("offline", false), prefs.getBoolean("avoid", true), prefs.getInt("limit", 0),
    ))
    val next = MutableStateFlow<Album?>(null)
    private val task = LatestTask(scope)
    private val visited = mutableSetOf<Long>()
    private var origin: Long? = null
    private var count = 0
    private var failures = 0
    private var manual: Long? = null
    private var onSelection: ((Boolean) -> Unit)? = null
    private var cancelled = false
    private var starting = false
    private var advancing = false

    fun configure(value: RelaySettings) {
        settings.value = value
        prefs.edit().putString("mode", value.mode.name).putBoolean("offline", value.offlineOnly)
            .putBoolean("avoid", value.avoidRecent).putInt("limit", value.limit).apply()
        Diag.log("Relay", "mode=${value.mode} offline=${value.offlineOnly} limit=${value.limit}")
        reset(origin)
    }

    fun reset(id: Long?) {
        visited.clear()
        count = 0
        failures = 0
        cancelled = false
        starting = false
        manual = null
        onSelection = null
        bind(id)
    }

    private fun bind(id: Long?) {
        origin = id
        if (id != null) visited.add(id)
        next.value = null
        select()
    }

    fun cancel() {
        cancelled = true
        manual = null
        onSelection = null
        interrupt()
        task.cancel()
        next.value = null
    }

    fun interrupt() {
        starting = false
        if (advancing) {
            advancing = false
            task.cancel()
        }
    }

    fun enqueue(id: Long, result: (Boolean) -> Unit) {
        if (origin == null || id == origin) return result(false)
        onSelection = result
        cancelled = false
        manual = id
        next.value = null
        select()
    }

    fun change() {
        manual = null
        onSelection = null
        select(avoid = next.value?.id)
    }

    fun ended() = select(advance = true)

    fun playing() {
        starting = false
        failures = 0
    }

    fun failed() {
        if (!starting) return
        starting = false
        count--
        if (++failures < 3) select(advance = true)
    }

    private fun select(advance: Boolean = false, avoid: Long? = null) {
        task.cancel()
        advancing = false
        val id = origin ?: return
        val options = settings.value
        val automatic = options.mode != RelayMode.OFF && (options.limit == 0 || count < options.limit)
        if (cancelled || (!automatic && manual == null)) {
            next.value = null
            return
        }
        advancing = advance
        task.launch {
            try {
                val local = (options.mode != RelayMode.OFF && options.offlineOnly) || discovery.offline()
                val pool = discovery.pool(local)
                ensureActive()
                val current = pool.albums.find { it.id == id } ?: discovery.album(id) ?: return@launch
                val excluded = visited + sessions.value.unfinishedAlbums()
                val preferred = manual ?: next.value?.id.takeIf { advance }
                val selected = pool.albums.find { it.id == preferred && (manual != null || it.id !in excluded) }
                    ?: if (manual == null) pool.next(current, options, excluded, avoid) else null
                ensureActive()
                next.value = selected
                onSelection?.invoke(selected != null)
                onSelection = null
                if (selected == null) manual = null
                if (!advance || selected == null) return@launch
                val queue = loader.resolve("album:${selected.id}", emptyList()) ?: return@launch
                ensureActive()
                advancing = false
                starting = true
                count++
                manual = null
                Diag.log("Relay", "start album=${selected.id} count=$count local=$local")
                start(queue, local)
                bind(selected.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                onSelection?.invoke(false)
                onSelection = null
                Diag.log("Relay", "selection failed: ${e.javaClass.simpleName}")
                next.value = null
            }
        }
    }
}
