package com.wonderlandkid.biliaudio.data.impl

import androidx.room.withTransaction
import com.wonderlandkid.biliaudio.data.db.AppDatabase
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.AlbumWithTracks
import com.wonderlandkid.biliaudio.data.model.BiliApiException
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.ImportMode
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.SegmentSpec
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** 诊断日志域标签（data 层导入链路）。 */
private const val TAG = "Import"
private const val SOURCE_BILIBILI = "bilibili"

/**
 * 专辑 / 曲目库：Room 持久化 + 专辑导入。
 *
 * 导入行为（与 docs/IMPORT_FORMATS.md 一致）：
 * - 同一 bvid 已存在时**覆盖更新**：保留原 id / createdAt / lastPlayedAt / playCount，替换元信息与分曲；
 * - 多 P 视频支持 [ImportMode.MULTI_PAGE]：每个分 P 自动成为一首曲目；曲目记录 sourceCid/page，
 *   播放层按曲目解析分 P 音频流，实现无需手动切歌的无缝队列。
 */
class AlbumRepositoryImpl(
    private val database: AppDatabase,
    private val biliRepository: BiliRepository,
) : AlbumRepository {

    private val albumDao = database.albumDao()
    private val trackDao = database.trackDao()

    override val albums = albumDao.observeAll()
    override val recentAlbums = albumDao.observeRecent()

    override val songs: Flow<List<TrackWithAlbum>> =
        combine(albums, trackDao.observeAll()) { library, tracks ->
            // DAO 已按曲号排序，按音乐库顺序展开即可。
            val byAlbum = tracks.groupBy { it.albumId }
            library.flatMap { album ->
                byAlbum[album.id].orEmpty().map { TrackWithAlbum(it, album) }
            }
        }

    override fun albumWithTracks(albumId: Long): Flow<AlbumWithTracks?> =
        combine(albumDao.observeById(albumId), trackDao.observeByAlbum(albumId)) { album, tracks ->
            album?.let { AlbumWithTracks(it, tracks) }
        }

    override suspend fun getAlbum(albumId: Long): Album? = albumDao.getById(albumId)

    override suspend fun getAlbumBySourceKey(source: String, bvid: String, page: Int): Album? =
        albumDao.getBySourceKey(source = source, bvid = bvid.trim(), page = page)

    override suspend fun getTracks(albumId: Long): List<Track> =
        trackDao.getByAlbum(albumId)

    override suspend fun trackOrders(albumIds: Set<Long>): Map<Long, List<String>> = buildMap {
        // 兼容 SQLite 最多绑定 999 个参数的设备。
        for (ids in albumIds.chunked(999)) putAll(trackDao.trackOrders(ids))
    }

    override suspend fun getTrack(trackId: Long): Track? = trackDao.getById(trackId)

    override suspend fun saveAlbumWithTracks(album: Album, tracks: List<Track>): Long =
        database.withTransaction {
            val now = System.currentTimeMillis()
            val previous = if (album.id > 0L) {
                albumDao.getById(album.id) ?: throw IllegalStateException("专辑不存在或已被删除")
            } else {
                null
            }
            val albumId = if (previous != null) {
                albumDao.update(
                    album.copy(
                        // 重复导入保留自定义封面；事务内读取可避免覆盖并发更换的新路径。
                        coverLocalPath = album.coverLocalPath?.takeIf { it.isNotBlank() }
                            ?: previous.coverLocalPath,
                        updatedAt = now,
                    ),
                )
                album.id
            } else {
                albumDao.insert(album.copy(createdAt = album.createdAt.takeIf { it > 0L } ?: now, updatedAt = now))
            }
            rewriteTracks(
                albumId = albumId,
                tracks = tracks,
                oldAlbumCid = previous?.cid ?: album.cid,
                newAlbumCid = album.cid,
                preferExplicitUid = true,
            )
            albumId
        }

    override suspend fun updateAlbum(album: Album) {
        albumDao.update(album.copy(updatedAt = System.currentTimeMillis()))
    }

    override suspend fun updateAlbumInfo(albumId: Long, title: String, artist: String): Boolean =
        albumDao.updateInfo(albumId, title, artist, System.currentTimeMillis()) > 0

    override suspend fun replaceTracks(albumId: Long, tracks: List<Track>) {
        database.withTransaction {
            val album = albumDao.getById(albumId)
                ?: throw IllegalStateException("专辑不存在或已被删除")
            rewriteTracks(
                albumId = albumId,
                tracks = tracks,
                oldAlbumCid = album.cid,
                newAlbumCid = album.cid,
                preferExplicitUid = true,
            )
            albumDao.update(album.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    // 同一事务内复用本专辑行号，响度缓存还会校验音源、时长和音质。
    private suspend fun rewriteTracks(
        albumId: Long,
        tracks: List<Track>,
        oldAlbumCid: Long,
        newAlbumCid: Long,
        preferExplicitUid: Boolean,
    ) {
        val previous = trackDao.getByAlbum(albumId)
        val matches = matchPreviousTracks(
            albumId = albumId,
            oldAlbumCid = oldAlbumCid,
            newAlbumCid = newAlbumCid,
            previous = previous,
            incoming = tracks,
            preferExplicitUid = preferExplicitUid,
        )
        trackDao.deleteByAlbum(albumId)
        if (tracks.isNotEmpty()) {
            trackDao.insertAll(tracks.mapIndexed { index, track ->
                track.forRewrite(albumId, index, matches[index])
            })
        }
    }

    internal suspend fun commitArchive(
        writes: List<ArchiveAlbumWrite>,
        previous: List<Album>?,
    ): List<Long> {
        val removed = if (previous == null) emptyList() else {
            val retainedIds = writes.map { it.album.id }.toSet()
            previous.filterNot { it.isLocal || it.id in retainedIds }
        }
        val ids = database.withTransaction {
            if (previous != null) {
                val current = albumDao.getAll().associateBy { it.id }
                check(current == previous.associateBy { it.id }) { "音乐库已变化，请重新开始覆盖恢复" }
                removed.forEach { albumDao.deleteById(it.id) }
            }
            writes.map { write ->
                val album = write.album
                val current = albumDao.getBySourceKey(album.source, album.bvid, album.page)
                check((current?.id ?: 0L) == album.id) { "专辑已变化，请重新导入" }
                val id = when {
                    current == null -> albumDao.insert(album)
                    write.tracksOnly -> current.id
                    else -> current.id.also { albumDao.update(album) }
                }
                write.tracks?.let { tracks ->
                    rewriteTracks(
                        albumId = id,
                        tracks = tracks,
                        oldAlbumCid = current?.cid ?: album.cid,
                        newAlbumCid = album.cid,
                        preferExplicitUid = false,
                    )
                }
                id
            }
        }
        removed.forEach { album -> deleteLocalCover(album.coverLocalPath) }
        return ids
    }

    override suspend fun deleteAlbum(albumId: Long) {
        val coverPath = albumDao.getById(albumId)?.coverLocalPath
        albumDao.deleteById(albumId)
        deleteLocalCover(coverPath)
    }

    private fun deleteLocalCover(path: String?) {
        if (path != null) runCatching { java.io.File(path).takeIf { it.isFile }?.delete() }
    }

    override suspend fun updateAlbumCover(albumId: Long, coverLocalPath: String?): Boolean {
        val previous = database.withTransaction {
            val current = albumDao.getById(albumId) ?: return@withTransaction null
            albumDao.update(current.copy(coverLocalPath = coverLocalPath, updatedAt = System.currentTimeMillis()))
            current
        } ?: return false
        if (previous.coverLocalPath != coverLocalPath) deleteLocalCover(previous.coverLocalPath)
        Diag.log("Cover", "update album=$albumId cover=${coverLocalPath ?: "<bilibili>"}")
        return true
    }

    /**
     * 记录播放：更新专辑最近播放时间 + 播放次数。
     * [trackId] 仅用于标识播的是哪首，当前统计粒度是专辑，故不落库。
     */
    override suspend fun markPlayed(albumId: Long, trackId: Long) {
        albumDao.markPlayed(albumId, System.currentTimeMillis())
    }

    override fun searchSongs(query: String): Flow<List<TrackWithAlbum>> {
        val trimmed = query.trim()
        return songs.map { list ->
            if (trimmed.isEmpty()) {
                list
            } else {
                list.filter { item ->
                    item.track.title.contains(trimmed, ignoreCase = true) ||
                        item.album.title.contains(trimmed, ignoreCase = true) ||
                        item.album.artist.contains(trimmed, ignoreCase = true)
                }
            }
        }
    }

    override fun searchAlbums(query: String): Flow<List<Album>> {
        val trimmed = query.trim()
        return albums.map { list ->
            if (trimmed.isEmpty()) {
                list
            } else {
                list.filter { album ->
                    album.title.contains(trimmed, ignoreCase = true) ||
                        album.artist.contains(trimmed, ignoreCase = true)
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // 导入
    // -----------------------------------------------------------------------

    override suspend fun importAlbum(request: AlbumImportRequest): ImportResult {
        val input = request.bvidOrUrl.trim()
        if (input.isEmpty()) return ImportResult.Failure(request.bvidOrUrl, "请输入 BV 号或视频链接")
        val importStartMs = System.currentTimeMillis()
        Diag.log(TAG, "import START mode=${request.mode} segments=${request.segments.size}")

        val info = try {
            biliRepository.previewVideo(input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BiliApiException) {
            return ImportResult.Failure(input, e.message ?: "获取视频信息失败")
        } catch (e: Exception) {
            return ImportResult.Failure(input, "获取视频信息失败：${e.message ?: "请检查网络后重试"}")
        }

        if (request.mode == ImportMode.MULTI_PAGE && info.pages.size > 1) {
            return importMultiPage(request = request, info = info, importStartMs = importStartMs)
        }

        val pageNo = request.page.coerceAtLeast(1)
        val page = info.pages.firstOrNull { it.page == pageNo }
            ?: info.pages.firstOrNull()?.takeIf { pageNo == 1 }
            ?: return ImportResult.Failure(input, "该视频没有第 $pageNo 个分 P，可能已失效")
        val cid = page.cid
        if (cid <= 0L) return ImportResult.Failure(input, "该视频缺少可播放的分 P 信息，可能已失效")

        val durationMs = page.durationMs.takeIf { it > 0L }
            ?: if (info.pages.size == 1) info.durationMs else 0L
        if (durationMs <= 0L) return ImportResult.Failure(input, "视频时长异常，无法导入")

        val albumTitle = request.albumTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (pageNo > 1 && page.title.isNotBlank()) "${info.title} P${pageNo}" else info.title
        val artist = request.artist?.trim()?.takeIf { it.isNotEmpty() } ?: info.ownerName
        val segmentSpecs = buildSegments(request.segments, durationMs)
        val existing = getAlbumBySourceKey(SOURCE_BILIBILI, info.bvid, pageNo)
        val now = System.currentTimeMillis()
        val album = Album(
            id = existing?.id ?: 0L,
            bvid = info.bvid,
            cid = cid,
            page = pageNo,
            pageCount = info.pages.size,
            title = albumTitle,
            artist = artist,
            coverUrl = info.coverUrl,
            durationMs = durationMs,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            lastPlayedAt = existing?.lastPlayedAt,
            playCount = existing?.playCount ?: 0,
        )
        return try {
            if (segmentSpecs.isEmpty() && existing != null) {
                val (albumId, trackCount) = updateAlbumMetadataKeepingTracks(album)
                Diag.log(
                    TAG,
                    "import KEEP_TRACKS bvid=${info.bvid} albums id=$albumId " +
                        "tracks=$trackCount durationMs=$durationMs in ${System.currentTimeMillis() - importStartMs}ms",
                )
                ImportResult.Success(albumId, albumTitle, trackCount, updatedExisting = true)
            } else {
                val tracks = segmentSpecs.mapIndexed { index, segment ->
                    val endMs = segmentSpecs.getOrNull(index + 1)?.startMs ?: durationMs
                    Track(
                        id = 0L,
                        albumId = 0L,
                        index = index,
                        title = segment.title,
                        startMs = segment.startMs,
                        endMs = endMs,
                    )
                }
                val albumId = saveAlbumWithTracks(album, tracks)
                Diag.log(
                    TAG,
                    "import DONE bvid=${info.bvid} albums id=$albumId " +
                        "tracks=${tracks.size} durationMs=$durationMs in ${System.currentTimeMillis() - importStartMs}ms",
                )
                ImportResult.Success(albumId, albumTitle, tracks.size, updatedExisting = existing != null)
            }
        } catch (e: ImportConflict) {
            ImportResult.Failure(input, e.message ?: "无法保留原有分曲")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportResult.Failure(input, "保存专辑失败：${e.message ?: "数据库错误"}")
        }
    }

    /** 无分曲重导已有专辑：事务内校验旧曲后只更新元信息，避免覆盖并发编辑。 */
    private suspend fun updateAlbumMetadataKeepingTracks(album: Album): Pair<Long, Int> =
        database.withTransaction {
            val previous = albumDao.getById(album.id)
                ?: throw ImportConflict("专辑不存在或已被删除")
            val oldTracks = trackDao.getByAlbum(album.id)
            if (oldTracks.isNotEmpty()) {
                if (previous.cid != album.cid) {
                    throw ImportConflict("视频音源已变化，请同时提供分曲后重新导入")
                }
                if (oldTracks.any { it.sourceCid > 0L }) {
                    throw ImportConflict("多 P 专辑请按分 P 导入，或提供分曲覆盖")
                }
                if (oldTracks.any { it.endMs > album.durationMs }) {
                    throw ImportConflict("视频时长变短，无法保留原有分曲")
                }
            }
            albumDao.update(
                album.copy(
                    coverLocalPath = album.coverLocalPath?.takeIf { it.isNotBlank() } ?: previous.coverLocalPath,
                    createdAt = previous.createdAt,
                    updatedAt = System.currentTimeMillis(),
                    lastPlayedAt = previous.lastPlayedAt,
                    playCount = previous.playCount,
                ),
            )
            album.id to oldTracks.size
        }

    /**
     * 多 P 视频导入：每个分 P 一首曲目。
     *
     * 曲目的 startMs/endMs 是整张专辑的累计时间轴（进度条/歌词用）；
     * sourceCid/sourcePage/sourceOffsetMs 记录实际音频来源，播放层按曲目解析各自的分 P 流。
     * 完整队列会交给 ExoPlayer，由媒体加载按需解析分 P 的音频。
     */
    private suspend fun importMultiPage(
        request: AlbumImportRequest,
        info: BiliVideoInfo,
        importStartMs: Long,
    ): ImportResult {
        val input = request.bvidOrUrl.trim()
        val pages = info.pages
            .sortedBy { it.page }
            .filter { it.cid > 0L && it.durationMs > 0L }
        if (pages.isEmpty()) {
            return ImportResult.Failure(input, "该视频没有可用的分 P 音频，无法导入")
        }
        val albumTitle = request.albumTitle?.trim()?.takeIf { it.isNotEmpty() } ?: info.title
        val artist = request.artist?.trim()?.takeIf { it.isNotEmpty() } ?: info.ownerName
        val totalDurationMs = pages.sumOf { it.durationMs }

        var cursorMs = 0L
        val tracks = pages.mapIndexed { index, page ->
            val startMs = cursorMs
            val endMs = startMs + page.durationMs
            cursorMs = endMs
            Track(
                id = 0L,
                albumId = 0L,
                index = index,
                title = page.title.trim().ifBlank { "P${page.page}" },
                startMs = startMs,
                endMs = endMs,
                sourceCid = page.cid,
                sourcePage = page.page,
                sourceOffsetMs = 0L,
            )
        }
        val firstPage = pages.first()
        val existing = getAlbumBySourceKey(SOURCE_BILIBILI, info.bvid, 1)
        val now = System.currentTimeMillis()
        val album = Album(
            id = existing?.id ?: 0L,
            bvid = info.bvid,
            // 多 P 专辑以第一 P 作为专辑封面/视频入口，实际播放按曲目 cid 解析
            cid = firstPage.cid,
            page = 1,
            pageCount = pages.size,
            title = albumTitle,
            artist = artist,
            coverUrl = info.coverUrl,
            durationMs = totalDurationMs,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            lastPlayedAt = existing?.lastPlayedAt,
            playCount = existing?.playCount ?: 0,
        )
        return try {
            val albumId = saveAlbumWithTracks(album, tracks)
            Diag.log(
                TAG,
                "import MULTI_PAGE DONE bvid=${info.bvid} albums id=$albumId " +
                    "pages=${pages.size} durationMs=$totalDurationMs in ${System.currentTimeMillis() - importStartMs}ms",
            )
            ImportResult.Success(albumId, albumTitle, tracks.size, updatedExisting = existing != null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportResult.Failure(input, "保存专辑失败：${e.message ?: "数据库错误"}")
        }
    }

    /**
     * 生成曲目分割方案：
     * - 未指定分割点 → **不生成任何曲目**（专辑处于「未分割」状态，播放时由播放器虚拟成整张一首，
     *   避免导入后出现一个需要手动删除的「整张专辑占位曲」）；
     * - 指定分割点 → 按开始时间排序、去重、裁剪到视频时长内，每首结束于下一首开始（最后一首到视频结束）。
     */
    private fun buildSegments(requested: List<SegmentSpec>, durationMs: Long): List<SegmentSpec> {
        if (requested.isEmpty()) return emptyList()
        val normalized = requested
            .filter { it.startMs in 0 until durationMs }
            .sortedBy { it.startMs }
            .distinctBy { it.startMs }
            .mapIndexed { index, segment ->
                SegmentSpec(
                    startMs = segment.startMs,
                    title = segment.title.trim().ifBlank { "曲目 ${index + 1}" },
                )
            }
        return normalized
    }

    private companion object {
    }

    private class ImportConflict(message: String) : Exception(message)
}

internal fun Track.forRewrite(
    albumId: Long,
    index: Int,
    previous: Track?,
): Track {
    val old = previous?.takeIf { it.albumId == albumId && it.uid.isNotBlank() }
    return copy(
        id = old?.id ?: 0L,
        uid = old?.uid ?: uid.ifBlank { java.util.UUID.randomUUID().toString() },
        albumId = albumId,
        index = index,
    )
}

/**
 * 匹配重写前后的曲目身份：普通编辑显式 UID 优先；归档优先按同源单流起点/多 P 唯一 sourceCid
 * 保留本机身份，未匹配才回退到归档 UID。新旧两侧重复 CID/起点都不按顺序猜测。
 */
internal fun matchPreviousTracks(
    albumId: Long,
    oldAlbumCid: Long,
    newAlbumCid: Long,
    previous: List<Track>,
    incoming: List<Track>,
    preferExplicitUid: Boolean,
): List<Track?> {
    val oldTracks = previous.filter { it.albumId == albumId && it.uid.isNotBlank() }
    val used = HashSet<Long>()
    val matches = arrayOfNulls<Track>(incoming.size)

    fun claim(index: Int, old: Track?) {
        if (old != null && matches[index] == null && used.add(old.id)) matches[index] = old
    }
    if (preferExplicitUid) {
        val oldByUid = oldTracks.associateBy { it.uid }
        incoming.forEachIndexed { index, track ->
            if (track.uid.isNotBlank()) claim(index, oldByUid[track.uid])
        }
    }
    val oldSingle = if (oldAlbumCid == newAlbumCid) {
        oldTracks.filter { it.sourceCid <= 0L }.groupBy { it.startMs }
    } else {
        emptyMap<Long, List<Track>>()
    }
    val oldMulti = oldTracks.filter { it.sourceCid > 0L }.groupBy { it.sourceCid }
    val candidateIndices = incoming.indices.filter {
        !preferExplicitUid || incoming[it].uid.isBlank()
    }
    candidateIndices.filter { incoming[it].sourceCid <= 0L }
        .groupBy { incoming[it].startMs }
        .forEach { (startMs, indices) ->
            val index = indices.singleOrNull() ?: return@forEach
            claim(index, oldSingle[startMs]?.singleOrNull())
        }
    candidateIndices.filter { incoming[it].sourceCid > 0L }
        .groupBy { incoming[it].sourceCid }
        .forEach { (cid, indices) ->
            val index = indices.singleOrNull() ?: return@forEach
            claim(index, oldMulti[cid]?.singleOrNull())
        }
    return matches.asList()
}
