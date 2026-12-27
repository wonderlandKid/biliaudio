package com.wonderlandkid.biliaudio.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.model.Track

/**
 * 应用数据库（单例）。
 *
 * 表：
 * - `albums`：专辑元信息 + 最近播放/播放次数；
 * - `tracks`：专辑切分出来的曲目（startMs/endMs），外键级联删除；
 * - `playlists` / `playlist_entries` / `track_stats`：歌单与听歌统计（v4，v7 增加分组键）；
 * - `lyrics`：歌词本机缓存（v6，按曲目稳定 uid 存原始文本，无外键，不进归档/备份）。
 *
 * 装配：`AppDatabase.getInstance(context)`。
 */
@TypeConverters(LyricSourceConverter::class)
@Database(
    entities = [
        Album::class,
        Track::class,
        PlaylistEntity::class,
        PlaylistEntryEntity::class,
        TrackStatsEntity::class,
        StoredLyrics::class,
    ],
    version = 7,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun albumDao(): AlbumDao

    abstract fun trackDao(): TrackDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun trackStatsDao(): TrackStatsDao

    /** 歌词本机缓存（v6 新增，歌词不进归档/备份）。 */
    abstract fun lyricsDao(): LyricsDao

    companion object {
        private const val DB_NAME = "biliaudio.db"

        /** v1 → v2：新增用户自定义封面本地路径列。 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE albums ADD COLUMN coverLocalPath TEXT")
            }
        }

        /** v2 → v3：多来源/多 P 稳定键（source+bvid+page）、tracks.uid。 */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // albums: 增加 source，唯一索引从 bvid 换成 (source,bvid,page)
                db.execSQL("ALTER TABLE albums ADD COLUMN source TEXT NOT NULL DEFAULT 'bilibili'")
                db.execSQL("DROP INDEX IF EXISTS index_albums_bvid")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_albums_source_bvid_page " +
                        "ON albums(source, bvid, page)",
                )
                // tracks: 增加 uid 并回填随机 UUID
                db.execSQL("ALTER TABLE tracks ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE tracks SET uid = lower(hex(randomblob(16))) WHERE uid = ''")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_tracks_uid ON tracks(uid)",
                )
            }
        }

        /** v3 → v4：用户歌单 + 听歌统计。 */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlists (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "name TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlist_entries (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "playlistId INTEGER NOT NULL, " +
                        "trackUid TEXT NOT NULL, " +
                        "albumId INTEGER NOT NULL, " +
                        "position INTEGER NOT NULL, " +
                        "FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(albumId) REFERENCES albums(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_entries_playlistId_trackUid " +
                        "ON playlist_entries(playlistId, trackUid)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_playlist_entries_albumId " +
                        "ON playlist_entries(albumId)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS track_stats (" +
                        "trackUid TEXT NOT NULL PRIMARY KEY, " +
                        "albumId INTEGER NOT NULL, " +
                        "playCount INTEGER NOT NULL, " +
                        "listenedMs INTEGER NOT NULL, " +
                        "lastPlayedAt INTEGER, " +
                        "FOREIGN KEY(albumId) REFERENCES albums(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_track_stats_albumId ON track_stats(albumId)",
                )
            }
        }

        /** v4 → v5：多 P 专辑曲目记录各自的分 P cid/page/源内起点。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN sourceCid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN sourcePage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN sourceOffsetMs INTEGER")
            }
        }

        /** v5 → v6：歌词本机缓存（按曲目存储键存原文 + 来源 + 偏移 + 手动/关闭标记，无外键）。 */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS lyrics (" +
                        "trackUid TEXT NOT NULL PRIMARY KEY, " +
                        "rawLyrics TEXT NOT NULL, " +
                        "sourceType TEXT NOT NULL, " +
                        "sourceName TEXT NOT NULL, " +
                        "delayMs INTEGER NOT NULL DEFAULT 0, " +
                        "isManual INTEGER NOT NULL DEFAULT 0, " +
                        "suppressed INTEGER NOT NULL DEFAULT 0, " +
                        "updatedAtMs INTEGER NOT NULL)",
                )
            }
        }

        /** v6 → v7：歌单条目保存显式分组键（旧条目保持 NULL）。 */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist_entries ADD COLUMN groupId TEXT")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME,
                ).addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                )
                    .build()
                    .also { instance = it }
            }
    }
}

class LyricSourceConverter {
    @TypeConverter
    fun read(value: String): LyricSourceType =
        LyricSourceType.entries.firstOrNull { it.name == value } ?: LyricSourceType.NONE

    @TypeConverter
    fun write(source: LyricSourceType): String = source.name
}
