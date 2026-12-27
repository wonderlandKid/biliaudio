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
import com.wonderlandkid.biliaudio.data.repository.alignGroupedSongs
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
            val tracks = ArrayList<TrackWithAlbum>(entries.size)
            val groupIds = ArrayList<String?>(entries.size)
            entries.forEach { entry ->
                val song = songsByUid[entry.trackUid] ?: return@forEach
                tracks += song
                groupIds += entry.groupId
            }
            PlaylistWithTracks(
                playlist = Playlist(
                    id = playlist.id,
                    name = playlist.name,
                    createdAt = playlist.createdAt,
                    updatedAt = playlist.updatedAt,
                    trackCount = tracks.size,
                ),
                tracks = tracks,
                groupIds = groupIds,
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

    override suspend fun addSongs(playlistId: Long, songs: List<TrackWithAlbum>) {
        appendGrouped(playlistId, songs, emptyList())
    }

    override suspend fun saveGrouped(
        id: Long?,
        name: String,
        songs: List<TrackWithAlbum>,
        groupIds: List<String?>,
    ): Long {
        val aligned = alignGroupedSongs(songs, groupIds)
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
            if (aligned.isNotEmpty()) {
                playlistDao.insertEntries(
                    aligned.mapIndexed { index, item ->
                        PlaylistEntryEntity(
                            playlistId = playlistId,
                            trackUid = item.song.track.uid,
                            albumId = item.song.album.id,
                            position = index,
                            groupId = item.groupId,
                        )
                    },
                )
            }
            playlistId
        }
    }

    override suspend fun appendGrouped(
        id: Long,
        songs: List<TrackWithAlbum>,
        groupIds: List<String?>,
    ) {
        val aligned = alignGroupedSongs(songs, groupIds)
        if (aligned.isEmpty()) return
        database.withTransaction {
            requireNotNull(playlistDao.getById(id)) { "歌单不存在" }
            val existingUids = playlistDao.getEntries(id).mapTo(HashSet()) { it.trackUid }
            var nextPosition = (playlistDao.maxPosition(id) ?: -1) + 1
            val entries = aligned
                .filter { existingUids.add(it.song.track.uid) }
                .map { item ->
                    PlaylistEntryEntity(
                        playlistId = id,
                        trackUid = item.song.track.uid,
                        albumId = item.song.album.id,
                        position = nextPosition++,
                        groupId = item.groupId,
                    )
                }
            if (entries.isNotEmpty()) {
                playlistDao.insertEntries(entries)
                playlistDao.touch(id, System.currentTimeMillis())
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
