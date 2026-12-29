package com.wonderlandkid.biliaudio.player

import android.content.Context
import androidx.room.Room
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
    private val loader: QueueLoader,
    database: QueueDatabase? = null,
) {
    private val history = QueueHistory()
    private val legacy = if (database == null) PlaybackSessionStore(context) else null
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

    private data class SavedQueue(val row: QueueRow, val cursor: QueueCursor?, val order: List<StoredItem>)

    suspend fun load(): PlaybackQueue? {
        try {
            var initial: PlaybackQueue? = null
            val rows = dao.load()
            val old = if (rows.isEmpty()) legacy?.load() else null
            val records = if (old == null) rows else listOf(
                QueueRow("album:${old.albumId}", 1, 1, Json.encodeToString(QueueCursor(old)), "[]"),
            )
            val decoded = withContext(Dispatchers.Default) {
                records.map { row ->
                    val cursor = runCatching { Json.decodeFromString<QueueCursor>(row.cursor) }.getOrNull()
                    val order = runCatching { decodeOrder(row.trackOrder) }.getOrDefault(emptyList())
                    SavedQueue(row, cursor, order)
                }
            }
            val batch = if (decoded.any { it.order.isNotEmpty() }) {
                loader.restoreIndex(decoded.any { (_, _, order) -> order.any { it.uid.startsWith("album:") } })
            } else null
            for ((row, cursor, order) in decoded) {
                serial = maxOf(serial, row.recent, row.slot)
                val queue = cursor?.let { loader.resolve(row.source, order, cursor, batch) }
                if (queue == null) {
                    writes.trySend { delete(row.source) }
                    continue
                }
                val target = queue.locate(cursor.copy(completed = false))
                history.put(Bookmark(row.source, queue.title, queue.entries[target.index], cursor, row.slot, row.recent, order, queue.covers()))
                if (latest?.key == row.source) initial = queue
                if (old != null) dao.put(row)
            }
            legacy?.clear()
            active = latest?.key
            publish()
            return initial
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diag.log("Play", "session load failed: ${e.javaClass.simpleName}")
            return null
        }
    }

    /** 保留已确认的书签和淘汰顺序，准备失败或连切时只丢弃临时展示。 */
    fun stage(queue: PlaybackQueue, state: PlaybackState, seed: Long, completed: Boolean) {
        val key = queue.contextKey
        val entry = queue.entries[state.currentIndex]
        val cursor = QueueCursor(checkNotNull(state.sessionAt(System.currentTimeMillis())), entry.track.uid, seed,
            completed, entry.itemId, queue.title, queue.edited, structured = true)
        val recent = ++serial
        val slot = history[key]?.slot ?: recent
        staged = Bookmark(key, queue.title, entry, cursor, slot, recent, queue.order(), queue.covers())
        active = key
        publish()
    }

    fun isCompleted(key: String) = (staged?.takeIf { it.key == key } ?: history[key])?.cursor?.completed == true

    fun save(state: PlaybackState, completed: Boolean, seed: Long) {
        val key = active ?: return
        if (state.queueKey != key) return
        val previous = staged ?: history[key] ?: return
        val session = state.sessionAt(System.currentTimeMillis()) ?: return
        val entry = state.currentEntry ?: return
        val cursor = previous.cursor.copy(session = session, uid = entry.track.uid, seed = seed,
            completed = completed, itemId = entry.itemId)
        val name = if (key.startsWith("album:") && !cursor.edited) entry.albumTitle else previous.title
        val updated = previous.copy(entry = entry, title = name, cursor = cursor)
        if (staged != null) {
            staged = null
            write(updated)
        } else {
            history.put(updated)
            writes.trySend { savePosition(key, Json.encodeToString(cursor)) }
            publish()
        }
    }

    private fun write(record: Bookmark) {
        val evicted = history.put(record)
        writes.trySend {
            replace(QueueRow(record.key, record.slot, record.recent, Json.encodeToString(record.cursor),
                Json.encodeToString(record.order)), evicted)
        }
        Diag.log("Play", "session confirmed type=${record.key.substringBefore(':')} count=${history.items.size} evict=${evicted != null}")
        publish()
    }

    fun rename(key: String, name: String) {
        val old = staged?.takeIf { it.key == key } ?: history[key] ?: return
        val updated = old.copy(title = name, cursor = old.cursor.copy(name = name, edited = true))
        if (staged?.key == key) {
            staged = updated
            publish()
        } else write(updated)
    }

    // 给非当前队列追加时，不能抢走冷启动焦点，也不能挤掉正在播放的队列。
    fun storeInactive(queue: PlaybackQueue, previous: Bookmark?): Boolean {
        if (staged != null || active == queue.contextKey || history[queue.contextKey] !== previous) return false
        val entry = queue.entries.first()
        val cursor = previous?.cursor ?: QueueCursor(PlaybackSession(entry.albumId, entry.track.id,
            entry.track.startMs, entry.track.index, 0), entry.track.uid, itemId = entry.itemId)
        val slot = previous?.slot ?: ++serial
        val recent = if (active == null) slot else {
            val current = history[active!!] ?: return false
            write(current.copy(recent = ++serial))
            serial - 1
        }
        write(Bookmark(queue.contextKey, queue.title, previous?.entry ?: entry,
            cursor.copy(name = queue.title, edited = true, structured = true), slot, recent, queue.order(), queue.covers()))
        return true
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
            QueueSummary(it.key, it.title, it.entry, it.cursor.session.positionMs, active == it.key, it.cursor.completed, it.covers, it.cursor.edited)
        }
    }
}
