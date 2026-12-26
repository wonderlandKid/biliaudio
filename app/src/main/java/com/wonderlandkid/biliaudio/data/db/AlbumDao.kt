package com.wonderlandkid.biliaudio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.wonderlandkid.biliaudio.data.model.Album
import kotlinx.coroutines.flow.Flow

/** 专辑表 DAO：列表/详情/搜索用 Flow 订阅，写操作用 suspend。 */
@Dao
interface AlbumDao {

    @Query("SELECT * FROM albums ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<Album>>

    /** 最近播放（按 lastPlayedAt 倒序，最多 [limit] 条）。 */
    @Query("SELECT * FROM albums WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<Album>>

    @Query("SELECT * FROM albums WHERE id = :albumId")
    fun observeById(albumId: Long): Flow<Album?>

    @Query("SELECT * FROM albums WHERE id = :albumId")
    suspend fun getById(albumId: Long): Album?

    @Query("SELECT * FROM albums WHERE source = :source AND bvid = :bvid AND page = :page LIMIT 1")
    suspend fun getBySourceKey(source: String, bvid: String, page: Int): Album?

    @Query("SELECT * FROM albums ORDER BY createdAt ASC")
    suspend fun getAll(): List<Album>

    /** 不使用 REPLACE：冲突会先删除旧专辑并级联清空分曲、歌单条目和统计。 */
    @Insert
    suspend fun insert(album: Album): Long

    @Update
    suspend fun update(album: Album)

    @Query("UPDATE albums SET title = :title, artist = :artist, updatedAt = :updatedAt WHERE id = :albumId")
    suspend fun updateInfo(albumId: Long, title: String, artist: String, updatedAt: Long): Int

    /** 记录一次播放：最近播放时间 + 播放次数 +1。 */
    @Query("UPDATE albums SET lastPlayedAt = :playedAt, playCount = playCount + 1 WHERE id = :albumId")
    suspend fun markPlayed(albumId: Long, playedAt: Long)

    @Query("DELETE FROM albums WHERE id = :albumId")
    suspend fun deleteById(albumId: Long)
}
