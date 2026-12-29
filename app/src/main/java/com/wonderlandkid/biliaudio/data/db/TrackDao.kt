package com.wonderlandkid.biliaudio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapColumn
import androidx.room.Query
import com.wonderlandkid.biliaudio.data.model.Track
import kotlinx.coroutines.flow.Flow

/** 曲目表 DAO。 */
@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks ORDER BY albumId ASC, `index` ASC")
    fun observeAll(): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY `index` ASC")
    fun observeByAlbum(albumId: Long): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY `index` ASC")
    suspend fun getByAlbum(albumId: Long): List<Track>

    @Query("SELECT albumId, uid FROM tracks WHERE albumId IN (:ids) ORDER BY albumId, `index`")
    suspend fun trackOrders(ids: List<Long>): Map<@MapColumn(columnName = "albumId") Long, List<@MapColumn(columnName = "uid") String>>

    @Query("SELECT * FROM tracks WHERE id = :trackId")
    suspend fun getById(trackId: Long): Track?

    /** 不使用 REPLACE：uid 冲突会误删其他专辑的曲目，事务应整体回滚。 */
    @Insert
    suspend fun insertAll(tracks: List<Track>)

    @Query("DELETE FROM tracks WHERE albumId = :albumId")
    suspend fun deleteByAlbum(albumId: Long)
}
