package com.wonderlandkid.biliaudio.data.impl

import androidx.room.withTransaction
import com.wonderlandkid.biliaudio.data.db.AppDatabase
import com.wonderlandkid.biliaudio.data.db.LyricEntity
import com.wonderlandkid.biliaudio.data.db.toModel
import com.wonderlandkid.biliaudio.data.model.LyricSourceType
import com.wonderlandkid.biliaudio.data.model.OnlineLyricCandidate
import com.wonderlandkid.biliaudio.data.model.StoredLyrics
import com.wonderlandkid.biliaudio.data.net.LyricsApiClient
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 歌词仓库实现：在线搜索委托 [LyricsApiClient]，本机快照存 Room 表 `lyrics`。
 * 保存保护、偏移与关闭/恢复语义见 [LyricsRepository]。
 */
class LyricsRepositoryImpl(
    private val database: AppDatabase,
    private val api: LyricsApiClient,
) : LyricsRepository {

    private val lyricsDao = database.lyricsDao()
    private val localUpdates = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val localLyricsUpdates = localUpdates.asSharedFlow()
    override val localLyrics = lyricsDao.observeLocal()

    override suspend fun importLocal(entries: List<LocalLyricsImport>) {
        database.withTransaction {
            entries.forEach { entry ->
                val existing = lyricsDao.getByTrackUid(entry.trackUid)
                lyricsDao.upsert(
                    LyricEntity(
                        trackUid = entry.trackUid,
                        rawLyrics = entry.rawLyrics,
                        sourceType = LyricSourceType.LOCAL_FILE.name,
                        sourceName = entry.sourceName,
                        delayMs = existing?.delayMs ?: 0L,
                        isManual = true,
                        suppressed = false,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
        entries.forEach { localUpdates.emit(it.trackUid) }
    }

    override suspend fun removeLocal(trackUid: String) {
        if (lyricsDao.deleteLocal(trackUid) > 0) localUpdates.emit(trackUid)
    }

    override suspend fun removeLocalBatch(trackUids: Set<String>) {
        val removed = database.withTransaction {
            trackUids.filter { lyricsDao.deleteLocal(it) > 0 }
        }
        removed.forEach { localUpdates.emit(it) }
    }

    override suspend fun searchLrclib(title: String, album: String, live: Boolean): List<OnlineLyricCandidate> =
        api.searchLrclib(title, album, live)

    override suspend fun searchOnline(title: String, artist: String): List<OnlineLyricCandidate> =
        api.search(title = title, artist = artist)

    override suspend fun getStored(trackUid: String): StoredLyrics? {
        if (trackUid.isBlank()) return null
        return lyricsDao.getByTrackUid(trackUid)?.toModel()
    }

    override suspend fun save(
        trackUid: String,
        rawLyrics: String,
        sourceType: LyricSourceType,
        sourceName: String,
        delayMs: Long,
        isManual: Boolean,
    ): StoredLyrics {
        if (trackUid.isBlank()) {
            return StoredLyrics(
                trackUid = trackUid,
                rawLyrics = rawLyrics,
                sourceType = sourceType,
                sourceName = sourceName,
                delayMs = delayMs,
                isManual = isManual,
                suppressed = false,
                updatedAtMs = 0L,
            )
        }

        val saved = database.withTransaction {
            val existing = lyricsDao.getByTrackUid(trackUid)
            if (sourceType == LyricSourceType.ONLINE && existing?.sourceType == LyricSourceType.LOCAL_FILE.name) {
                if (isManual && existing.suppressed) {
                    lyricsDao.resumeLocal(trackUid)
                    return@withTransaction existing.toModel().copy(suppressed = false)
                }
                return@withTransaction existing.toModel()
            }
            // 自动匹配不能覆盖用户手动选择 / 已关闭歌词
            if (!isManual && existing != null && (existing.isManual || existing.suppressed)) {
                return@withTransaction existing.toModel()
            }

            val entity = LyricEntity(
                trackUid = trackUid,
                rawLyrics = rawLyrics,
                sourceType = sourceType.name,
                sourceName = sourceName,
                delayMs = delayMs,
                isManual = isManual,
                // 手动保存会清掉「已关闭」；自动保存路径不会遇到 suppressed 行（上面已回退）
                suppressed = false,
                updatedAtMs = System.currentTimeMillis(),
            )
            lyricsDao.upsert(entity)
            entity.toModel()
        }
        if (sourceType == LyricSourceType.LOCAL_FILE) localUpdates.emit(trackUid)
        return saved
    }

    override suspend fun updateDelay(trackUid: String, delayMs: Long) {
        if (trackUid.isBlank()) return
        // 只更新已有行；没有快照时忽略
        lyricsDao.updateDelay(
            trackUid = trackUid,
            delayMs = delayMs,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    override suspend fun suppress(trackUid: String) {
        if (trackUid.isBlank()) return
        val now = System.currentTimeMillis()
        val updated = lyricsDao.markSuppressed(trackUid, now)
        if (updated > 0) return
        // 没有快照时补一条空快照行，保证「关闭状态」可持久化
        lyricsDao.upsert(
            LyricEntity(
                trackUid = trackUid,
                rawLyrics = "",
                sourceType = LyricSourceType.NONE.name,
                sourceName = "",
                delayMs = 0L,
                isManual = false,
                suppressed = true,
                updatedAtMs = now,
            ),
        )
    }

    override suspend fun restore(trackUid: String) {
        if (trackUid.isBlank()) return
        database.withTransaction {
            if (lyricsDao.resumeLocal(trackUid) == 0) lyricsDao.delete(trackUid)
        }
    }
}
