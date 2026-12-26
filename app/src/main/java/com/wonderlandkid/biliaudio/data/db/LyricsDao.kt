package com.wonderlandkid.biliaudio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsEntry
import kotlinx.coroutines.flow.Flow

/** 歌词本机缓存 DAO（表 `lyrics`，见 [StoredLyrics]）。 */
@Dao
interface LyricsDao {
    @Query("SELECT trackUid, sourceName FROM lyrics WHERE sourceType = 'LOCAL_FILE' ORDER BY updatedAtMs DESC")
    fun observeLocal(): Flow<List<LocalLyricsEntry>>

    @Query("DELETE FROM lyrics WHERE trackUid = :trackUid AND sourceType = 'LOCAL_FILE'")
    suspend fun deleteLocal(trackUid: String): Int


    @Query("SELECT * FROM lyrics WHERE trackUid = :trackUid")
    suspend fun getByTrackUid(trackUid: String): StoredLyrics?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StoredLyrics)

    /** 只更新已有行的偏移；无该行时返回 0（不新建）。 */
    @Query(
        "UPDATE lyrics SET delayMs = :delayMs, updatedAtMs = :updatedAtMs " +
            "WHERE trackUid = :trackUid",
    )
    suspend fun updateDelay(trackUid: String, delayMs: Long, updatedAtMs: Long): Int

    /** 标记关闭歌词；无该行时返回 0（由仓库层补空快照行）。 */
    @Query(
        "UPDATE lyrics SET suppressed = 1, updatedAtMs = :updatedAtMs " +
            "WHERE trackUid = :trackUid",
    )
    suspend fun markSuppressed(trackUid: String, updatedAtMs: Long): Int

    @Query("UPDATE lyrics SET suppressed = 0 WHERE trackUid = :trackUid AND sourceType = 'LOCAL_FILE'")
    suspend fun resumeLocal(trackUid: String): Int

    @Query("DELETE FROM lyrics WHERE trackUid = :trackUid")
    suspend fun delete(trackUid: String)
}
