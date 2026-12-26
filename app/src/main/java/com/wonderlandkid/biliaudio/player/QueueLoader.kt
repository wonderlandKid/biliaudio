package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.wholeAlbumTrack
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal class QueueLoader(private val albums: AlbumRepository, private val playlists: PlaylistRepository) {
    suspend fun load(request: QueueRequest): PlaybackQueue? = when (request) {
        is QueueRequest.Resume -> resolve(request.key, request.saved.order)
        is QueueRequest.Album -> resolve(request.key, emptyList()) ?: error("专辑不存在或已被删除")
        is QueueRequest.Songs -> withContext(Dispatchers.IO) {
            require(request.songs.isNotEmpty()) { "没有可播放的歌曲" }
            val id = request.key.substringAfter("playlist:", "").toLongOrNull()
            val name = id?.let { playlistId -> playlists.playlists.first().first { it.id == playlistId }.name }
            mixed(request.key, request.songs, name)
        }
    }

    suspend fun album(album: Album): PlaybackQueue {
        val tracks = albums.getTracks(album.id).ifEmpty { listOf(album.wholeAlbumTrack()) }
        return PlaybackQueue(album, PlaybackMapping.buildQueueEntries(album, tracks))
    }

    suspend fun resolve(key: String, order: List<String>): PlaybackQueue? = withContext(Dispatchers.IO) {
        val id = key.substringAfter(':').toLongOrNull()
        when {
            key.startsWith("album:") -> id?.let { albums.getAlbum(it) }?.let { album(it) }
            key.startsWith("playlist:") -> {
                val list = playlists.playlistWithTracks(id ?: return@withContext null).first()
                list?.takeIf { it.tracks.isNotEmpty() }?.let { mixed(key, it.tracks, it.playlist.name) }
            }
            else -> {
                val byUid = albums.songs.first().associateBy { it.track.uid }
                order.mapNotNull(byUid::get).takeIf { it.isNotEmpty() }?.let { mixed(key, it, null) }
            }
        }
    }

    private fun mixed(key: String, songs: List<TrackWithAlbum>, name: String?) = PlaybackQueue(
        PlaybackMapping.buildQueueEntries(songs), songs.associate { it.album.id to it.album },
        key, key.startsWith("artist:"), name ?: key.substringAfter("artist:", "音乐库"),
    )
}
