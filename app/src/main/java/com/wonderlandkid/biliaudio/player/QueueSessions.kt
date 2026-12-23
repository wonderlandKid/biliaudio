package com.wonderlandkid.biliaudio.player

import android.content.Context
import androidx.room.Room
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 主线程持有轻量快照。单一写入协程确保旧进度不会晚于新队列落盘。 */
internal class QueueSessions(
    context: Context,
    scope: CoroutineScope,
    private val albums: AlbumRepository,
    private val playlists: PlaylistRepository,
    database: QueueDatabase? = null,
) {
    private val history = QueueHistory()
    private val dao = (database ?: Room.databaseBuilder(context, QueueDatabase::class.java, "queue-sessions.db").build()).queues()
    private val writes = Channel<suspend QueueDao.() -> Unit>(Channel.UNLIMITED)
    private val summaries = MutableStateFlow<List<QueueSummary>>(emptyList())
    val sessions = summaries.asStateFlow()
    private var serial = 0L
    private var staged: Bookmark? = null
    var active: String? = null
        private set
    operator fun get(key: String) = history[key]
    val latest get() = history.latest

    init {
        scope.launch(Dispatchers.IO) {
            for (write in writes) {
                try {
                    dao.write()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Diag.log("Play", "session write failed: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    val ready = scope.async {
        try {
            val legacy = if (database == null) PlaybackSessionStore(context) else null
            val rows = dao.load()
            val old = if (rows.isEmpty()) legacy?.load() else null
            val records = if (old == null) rows else listOf(
                QueueRow("album:${old.albumId}", 1, 1, Json.encodeToString(QueueCursor(old)), "[]"),
            )
            for (row in records) {
                serial = maxOf(serial, row.recent, row.slot)
                val cursor = runCatching { Json.decodeFromString<QueueCursor>(row.cursor) }.getOrNull()
                val order = runCatching { Json.decodeFromString<List<String>>(row.trackOrder) }.getOrDefault(emptyList())
                val queue = cursor?.let { resolve(row.source, order) }
                if (queue == null) {
                    writes.trySend { delete(row.source) }
                    continue
                }
                val target = queue.locate(cursor.copy(completed = false))
                history.put(Bookmark(row.source, queue.title, queue.entries[target.index], cursor, row.slot, row.recent, order))
                if (old != null) dao.put(row)
            }
            legacy?.clear()
            active = latest?.key
            publish()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diag.log("Play", "session load failed: ${e.javaClass.simpleName}")
        }
    }

    suspend fun resolve(key: String, order: List<String>): PlaybackQueue? =
        withContext(Dispatchers.IO) { readQueue(key, order) }

    private suspend fun readQueue(key: String, order: List<String>): PlaybackQueue? {
        val id = key.substringAfter(':').toLongOrNull()
        if (key.startsWith("album:")) {
            val album = albums.getAlbum(id ?: return null) ?: return null
            val tracks = albums.getTracks(album.id).ifEmpty { listOf(album.wholeAlbumTrack()) }
            return PlaybackQueue(album, PlaybackMapping.buildQueueEntries(album, tracks))
        }
        val artist = key.startsWith("artist:")
        val playlist = if (key.startsWith("playlist:")) {
            playlists.playlistWithTracks(id ?: return null).first() ?: return null
        } else null
        val songs = playlist?.tracks ?: run {
            val byUid = albums.songs.first().associateBy { it.track.uid }
            order.mapNotNull(byUid::get)
        }
        if (songs.isEmpty()) return null
        val title = playlist?.playlist?.name ?: if (artist) key.substringAfter(':') else "音乐库"
        return PlaybackQueue(PlaybackMapping.buildQueueEntries(songs), songs.associate { it.album.id to it.album },
            key, artist, title)
    }

    /** 保留已确认的书签和淘汰顺序，准备失败或连切时只丢弃临时展示。 */
    fun stage(queue: PlaybackQueue, state: PlaybackState, seed: Long, completed: Boolean) {
        val key = queue.contextKey
        val entry = queue.entries[state.currentIndex]
        val cursor = QueueCursor(checkNotNull(state.sessionAt(System.currentTimeMillis())), entry.track.uid, seed, completed)
        val order = if (queue.preShuffled || key == "library") queue.entries.map { it.track.uid } else emptyList()
        val recent = ++serial
        val slot = history[key]?.slot ?: recent
        staged = Bookmark(key, queue.title, entry, cursor, slot, recent, order)
        active = key
        publish()
    }

    fun isCompleted(key: String) = (staged?.takeIf { it.key == key } ?: history[key])?.cursor?.completed == true

    fun save(state: PlaybackState, completed: Boolean, seed: Long) {
        val key = active ?: return
        if (state.queueKey != key) return
        val previous = staged ?: history[key] ?: return
        val session = state.sessionAt(System.currentTimeMillis()) ?: return
        val entry = state.queue.getOrNull(state.currentIndex) ?: return
        val cursor = QueueCursor(session, entry.track.uid, seed, completed)
        val name = if (key.startsWith("album:")) entry.albumTitle else previous.title
        val evicted = history.put(previous.copy(entry = entry, title = name, cursor = cursor))
        if (staged != null) {
            staged = null
            writes.trySend {
                replace(QueueRow(key, previous.slot, previous.recent, Json.encodeToString(cursor),
                    Json.encodeToString(previous.order)), evicted)
            }
            Diag.log("Play", "session confirmed type=${key.substringBefore(':')} count=${history.items.size} evict=${evicted != null}")
        } else {
            writes.trySend { savePosition(key, Json.encodeToString(cursor)) }
        }
        publish()
    }

    fun remove(key: String) {
        if (staged?.key == key) staged = null
        history.remove(key)
        if (active == key) active = null
        writes.trySend { delete(key) }
        publish()
    }

    private fun publish() {
        summaries.value = history.preview(staged).map {
            QueueSummary(it.key, it.title, it.entry, it.cursor.session.positionMs, active == it.key, it.cursor.completed)
        }
    }
}
