package com.wonderlandkid.biliaudio.player

import androidx.room.*

/** 曲序仅在创建/重建时写入，进度更新不重写长列表。 */
@Entity
internal data class QueueRow(
    @PrimaryKey val source: String,
    val slot: Long,
    val recent: Long,
    val cursor: String,
    val trackOrder: String,
)

@Dao
internal interface QueueDao {
    @Query("SELECT * FROM QueueRow ORDER BY slot")
    suspend fun load(): List<QueueRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: QueueRow)

    @Query("DELETE FROM QueueRow WHERE source = :key")
    suspend fun delete(key: String)

    @Transaction
    suspend fun replace(row: QueueRow, evicted: String?) {
        if (evicted != null) delete(evicted)
        put(row)
    }

    @Query("UPDATE QueueRow SET cursor = :cursor WHERE source = :key")
    suspend fun savePosition(key: String, cursor: String)
}

@Database(entities = [QueueRow::class], version = 1, exportSchema = false)
internal abstract class QueueDatabase : RoomDatabase() {
    abstract fun queues(): QueueDao
}
