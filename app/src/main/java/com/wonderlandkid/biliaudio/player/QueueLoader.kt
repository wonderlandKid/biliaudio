package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.indexWithWholeAlbums
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal class QueueLoader(private val albums: AlbumRepository, private val playlists: PlaylistRepository) {
    suspend fun load(request: QueueRequest): PlaybackQueue? = when (request) {
        is QueueRequest.Discography -> withContext(Dispatchers.IO) {
            val library = albums.songs.first().groupBy { it.album.id }
            val songs = request.albums.flatMap { library[it.id] ?: listOf(TrackWithAlbum(it.wholeAlbumTrack(), it)) }
            mixed(request.key, songs, null, songs.groupBy({ it.album.id }, { it.track.uid }))
        }
        is QueueRequest.Resume -> resolve(request.key, request.saved.order, request.saved.cursor)
        is QueueRequest.Album -> resolve(request.key, emptyList()) ?: error("专辑不存在或已被删除")
        is QueueRequest.Songs -> withContext(Dispatchers.IO) {
            require(request.songs.isNotEmpty()) { "没有可播放的歌曲" }
            val id = request.key.substringAfter("playlist:", "").toLongOrNull()
            val source = id?.let { playlists.playlistWithTracks(it).first() }
            mixed(request.key, request.songs, source?.playlist?.name)
        }
    }

    suspend fun album(album: Album): PlaybackQueue {
        val tracks = albums.getTracks(album.id).ifEmpty { listOf(album.wholeAlbumTrack()) }
        return PlaybackQueue(album, PlaybackMapping.buildQueueEntries(album, tracks))
    }

    // 冷启动的书签共用一次快照。主动切换时重新读取，避免沿用已删除的分曲。
    class RestoreIndex(val byUid: Map<String, TrackWithAlbum>, val orders: Map<Long, List<String>>)

    suspend fun restoreIndex(whole: Boolean): RestoreIndex = withContext(Dispatchers.IO) {
        val songs = albums.songs.first()
        val byUid = if (whole) songs.indexWithWholeAlbums(albums.albums.first()) else songs.associateBy { it.track.uid }
        RestoreIndex(byUid, songs.groupBy({ it.album.id }, { it.track.uid }))
    }

    suspend fun resolve(
        key: String, order: List<StoredItem>, cursor: QueueCursor? = null, batch: RestoreIndex? = null,
    ): PlaybackQueue? = withContext(Dispatchers.IO) {
        val id = key.substringAfter(':').toLongOrNull()
        when {
            order.isEmpty() && key.startsWith("album:") -> id?.let { albums.getAlbum(it) }?.let {
                val source = album(it)
                if (cursor?.edited == true) source.copy(title = cursor.name ?: source.title, edited = true) else source
            }
            order.isEmpty() && key.startsWith("playlist:") -> {
                val list = playlists.playlistWithTracks(id ?: return@withContext null).first()
                list?.takeIf { it.tracks.isNotEmpty() }?.let { mixed(key, it.tracks, it.playlist.name) }
            }
            else -> {
                val index = batch ?: restoreIndex(order.any { it.uid.startsWith("album:") })
                val byUid = index.byUid
                val kept = order.filter { it.uid in byUid }
                if (kept.isEmpty()) return@withContext null
                val songs = kept.map { byUid.getValue(it.uid) }
                val orders = songs.map { it.album.id }.distinct().associateWith { index.orders[it].orEmpty() }
                if (cursor?.structured != true) return@withContext mixed(key, songs, null, orders)
                val entries = PlaybackMapping.buildQueueEntries(songs).mapIndexed { index, entry ->
                    val item = kept[index]
                    entry.copy(itemId = item.id, priority = item.priority)
                }
                PlaybackQueue(entries, songs.associate { it.album.id to it.album }, key,
                    key.startsWith("artist:"), cursor.name ?: entries.first().albumTitle, cursor.edited,
                    orders)
            }
        }
    }

    suspend fun ordersFor(songs: List<TrackWithAlbum>) = withContext(Dispatchers.IO) {
        albums.trackOrders(songs.mapTo(hashSetOf()) { it.album.id })
    }

    private suspend fun mixed(
        key: String, songs: List<TrackWithAlbum>, name: String?,
        orders: Map<Long, List<String>>? = null,
    ): PlaybackQueue {
        return PlaybackQueue(
            PlaybackMapping.buildQueueEntries(songs),
            songs.associate { it.album.id to it.album },
            key, key.startsWith("artist:"), name ?: when {
                key.isDiscography() -> key.substringAfter(':') + " · 全部专辑"
                else -> key.substringAfter("artist:", "音乐库")
            },
            albumOrder = orders ?: ordersFor(songs),
        )
    }
}
