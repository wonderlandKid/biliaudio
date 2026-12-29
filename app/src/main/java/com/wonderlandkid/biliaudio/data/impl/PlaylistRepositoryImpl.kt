package com.wonderlandkid.biliaudio.data.impl

import androidx.room.withTransaction
import com.wonderlandkid.biliaudio.data.db.AppDatabase
import com.wonderlandkid.biliaudio.data.db.PlaylistEntity
import com.wonderlandkid.biliaudio.data.db.PlaylistEntryEntity
import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.data.model.PlaylistWithTracks
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.indexWithWholeAlbums
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.PlaylistRepository
import com.wonderlandkid.biliaudio.data.repository.uniqueSongs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class PlaylistRepositoryImpl(
    private val database: AppDatabase,
    private val albumRepository: AlbumRepository,
) : PlaylistRepository {

    private val playlistDao = database.playlistDao()

    override val playlists: Flow<List<Playlist>> =
        playlistDao.observeSummaries().map { rows ->
            rows.map { row ->
                Playlist(
                    id = row.id,
                    name = row.name,
                    createdAt = row.createdAt,
                    updatedAt = row.updatedAt,
                    trackCount = row.trackCount,
                )
            }
        }

    override fun playlistWithTracks(playlistId: Long): Flow<PlaylistWithTracks?> =
        combine(
            playlistDao.observeById(playlistId),
            playlistDao.observeEntries(playlistId),
            albumRepository.songs,
            albumRepository.albums,
        ) { playlist, entries, songs, albums ->
            if (playlist == null) return@combine null
            val songsByUid = songs.indexWithWholeAlbums(albums)
            val tracks = entries.mapNotNull { songsByUid[it.trackUid] }
            PlaylistWithTracks(
                playlist = Playlist(
                    id = playlist.id,
                    name = playlist.name,
                    createdAt = playlist.createdAt,
                    updatedAt = playlist.updatedAt,
                    trackCount = tracks.size,
                ),
                tracks = tracks,
            )
        }

    override suspend fun createPlaylist(name: String): Long {
        val now = System.currentTimeMillis()
        return playlistDao.insertPlaylist(
            PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now),
        )
    }

    override suspend fun renamePlaylist(playlistId: Long, name: String) {
        playlistDao.rename(playlistId, name.trim(), System.currentTimeMillis())
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.delete(playlistId)
    }

    private suspend fun insertSongs(id: Long, songs: List<TrackWithAlbum>, start: Int = 0) {
        if (songs.isEmpty()) return
        playlistDao.insertEntries(songs.mapIndexed { index, item ->
            PlaylistEntryEntity(
                playlistId = id,
                trackUid = item.track.uid,
                albumId = item.album.id,
                position = start + index,
            )
        })
    }

    override suspend fun savePlaylist(
        id: Long?,
        name: String,
        songs: List<TrackWithAlbum>,
    ): Long {
        val unique = songs.uniqueSongs()
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val playlistId = if (id == null) {
                playlistDao.insertPlaylist(
                    PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now),
                )
            } else {
                requireNotNull(playlistDao.getById(id)) { "歌单不存在" }
                playlistDao.rename(id, name.trim(), now)
                playlistDao.deleteEntries(id)
                id
            }
            insertSongs(playlistId, unique)
            playlistId
        }
    }

    override suspend fun addSongs(playlistId: Long, songs: List<TrackWithAlbum>) {
        val unique = songs.uniqueSongs()
        if (unique.isEmpty()) return
        database.withTransaction {
            requireNotNull(playlistDao.getById(playlistId)) { "歌单不存在" }
            val existingUids = playlistDao.getEntries(playlistId).mapTo(HashSet()) { it.trackUid }
            val additions = unique.filterNot { it.track.uid in existingUids }
            if (additions.isNotEmpty()) {
                insertSongs(playlistId, additions, (playlistDao.maxPosition(playlistId) ?: -1) + 1)
                playlistDao.touch(playlistId, System.currentTimeMillis())
            }
        }
    }

    override suspend fun removeSong(playlistId: Long, trackUid: String) {
        database.withTransaction {
            playlistDao.deleteEntry(playlistId, trackUid)
            playlistDao.touch(playlistId, System.currentTimeMillis())
        }
    }
}
