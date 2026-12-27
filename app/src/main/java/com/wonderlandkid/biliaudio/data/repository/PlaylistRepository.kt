package com.wonderlandkid.biliaudio.data.repository

import com.wonderlandkid.biliaudio.data.model.Playlist
import com.wonderlandkid.biliaudio.data.model.PlaylistWithTracks
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlinx.coroutines.flow.Flow

/** 用户自建歌单（Room 持久化；歌曲用稳定 trackUid 关联）。 */
interface PlaylistRepository {
    val playlists: Flow<List<Playlist>>

    fun playlistWithTracks(playlistId: Long): Flow<PlaylistWithTracks?>

    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(playlistId: Long, name: String)
    suspend fun deletePlaylist(playlistId: Long)

    /** 追加歌曲；已存在的 trackUid 会忽略，不产生重复。 */
    suspend fun addSongs(playlistId: Long, songs: List<TrackWithAlbum>)

    /**
     * 新建或整体替换歌单（保留输入顺序与分组）；重复 trackUid 只保留首次出现。
     * [id] 为 null 时新建并返回新 id，否则替换该歌单。
     */
    suspend fun saveGrouped(
        id: Long?,
        name: String,
        songs: List<TrackWithAlbum>,
        groupIds: List<String?>,
    ): Long

    /** 追加歌曲及对齐的分组键；已存在的 trackUid 会忽略，不产生重复。 */
    suspend fun appendGrouped(
        id: Long,
        songs: List<TrackWithAlbum>,
        groupIds: List<String?>,
    )

    suspend fun removeSong(playlistId: Long, trackUid: String)
}

internal data class GroupedSong(
    val song: TrackWithAlbum,
    val groupId: String?,
)

/** 按顺序保留每首歌曲首次出现，并与分组键对齐；空 UID 丢弃，空白分组键视为散曲。 */
internal fun alignGroupedSongs(
    songs: List<TrackWithAlbum>,
    groupIds: List<String?>,
): List<GroupedSong> {
    val seen = HashSet<String>()
    return songs.mapIndexedNotNull { index, song ->
        val uid = song.track.uid
        if (uid.isBlank() || !seen.add(uid)) {
            null
        } else {
            GroupedSong(song, groupIds.getOrNull(index)?.takeIf { it.isNotBlank() })
        }
    }
}
