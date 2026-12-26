package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import com.wonderlandkid.biliaudio.BuildConfig
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.LOCAL_ALBUM_SOURCE
import com.wonderlandkid.biliaudio.data.model.isLocal
import com.wonderlandkid.biliaudio.data.model.ArchiveAlbum
import com.wonderlandkid.biliaudio.data.model.ArchiveCover
import com.wonderlandkid.biliaudio.data.model.ArchiveFormatException
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveImportReport
import com.wonderlandkid.biliaudio.data.model.ArchiveItemAction
import com.wonderlandkid.biliaudio.data.model.ArchiveItemResult
import com.wonderlandkid.biliaudio.data.model.ArchiveKind
import com.wonderlandkid.biliaudio.data.model.ArchiveParseError
import com.wonderlandkid.biliaudio.data.model.ArchivePreview
import com.wonderlandkid.biliaudio.data.model.ArchivePreviewItem
import com.wonderlandkid.biliaudio.data.model.ArchiveSegment
import com.wonderlandkid.biliaudio.data.model.ArchiveSettingsDocument
import com.wonderlandkid.biliaudio.data.model.ArchiveZip
import com.wonderlandkid.biliaudio.data.model.ArchiveTreeEntry
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.LibraryArchive
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.net.BiliUrlParser
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.CoverCandidate
import com.wonderlandkid.biliaudio.data.repository.replaceCover
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.LibraryArchiveRepository
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeBase64
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * 音乐库归档仓库（v3 分域 bundle）。
 *
 * - 整库导出 = 目录 bundle：manifest.json + library.json + settings.json(可选) + covers/；
 * - 单专辑 ZIP 内的 album.json 内嵌封面；
 * - 导入按 albumKey upsert；REPLACE 前自动备份为私有目录下的 bundle；
 * - 设置只在 REPLACE 恢复时应用（默认不覆盖本地设置）。
 */
class LibraryArchiveRepositoryImpl internal constructor(
    private val backupDir: File?,
    private val albumRepository: AlbumRepository,
    private val biliRepository: BiliRepository,
    private val settingsRepository: SettingsRepository,
    private val albumCoverRepository: AlbumCoverRepository = NoopAlbumCoverRepository,
    private val codec: LibraryArchiveCodec = LibraryArchiveCodec(),
    private val bundleCodec: ArchiveBundleCodec = ArchiveBundleCodec(codec),
    private val commitAlbums: suspend (List<ArchiveAlbumWrite>, List<Album>?) -> List<Long>,
) : LibraryArchiveRepository {

    private val importMutex = Mutex()

    internal constructor(
        context: Context,
        albumRepository: AlbumRepository,
        biliRepository: BiliRepository,
        settingsRepository: SettingsRepository,
        albumCoverRepository: AlbumCoverRepository = NoopAlbumCoverRepository,
        codec: LibraryArchiveCodec = LibraryArchiveCodec(),
        commitAlbums: suspend (List<ArchiveAlbumWrite>, List<Album>?) -> List<Long>,
    ) : this(
        backupDir = File(context.applicationContext.filesDir, "backups"),
        albumRepository = albumRepository,
        biliRepository = biliRepository,
        settingsRepository = settingsRepository,
        albumCoverRepository = albumCoverRepository,
        codec = codec,
        commitAlbums = commitAlbums,
    )

    // ------------------------------------------------------------------
    // 导出
    // ------------------------------------------------------------------

    /** 单专辑分享 JSON（kind=album，封面内嵌 base64 以保持单文件可分享）。 */
    override suspend fun exportAlbumJson(albumId: Long): String? {
        val album = albumRepository.getAlbum(albumId)?.takeUnless { it.isLocal } ?: return null
        val tracks = albumRepository.getTracks(albumId)
        val albumEntry = album.toArchiveAlbum(tracks)
        return codec.encode(
            LibraryArchive.create(
                kind = ArchiveKind.ALBUM,
                albums = listOf(albumEntry),
                exportedAt = nowIso(),
                appVersion = BuildConfig.VERSION_NAME,
            ),
        )
    }

    /** 整库 bundle 的全部文件（manifest/library/settings/covers）。 */
    override suspend fun exportTreeEntries(): List<ArchiveTreeEntry> {
        val albums = albumRepository.albums.first().filterNot { it.isLocal }
        val archiveAlbums = ArrayList<ArchiveAlbum>(albums.size)
        val coverBytes = LinkedHashMap<String, ByteArray>()
        for (album in albums) {
            val tracks = albumRepository.getTracks(album.id)
            archiveAlbums += album.toArchiveAlbum(tracks, coverBytes)
        }
        val library = LibraryArchive.create(
            kind = ArchiveKind.LIBRARY,
            albums = archiveAlbums,
            exportedAt = nowIso(),
            appVersion = BuildConfig.VERSION_NAME,
        )
        val settings = ArchiveSettingsDocument(
            audioQuality = settingsRepository.settings.value.audioQuality.name,
            darkTheme = settingsRepository.settings.value.darkTheme,
            diagnosticLogsEnabled = settingsRepository.settings.value.diagnosticLogsEnabled,
        )
        return bundleCodec.buildEntries(
            library = library,
            settings = settings,
            playlists = null,
            coverBytes = coverBytes,
        ).also { Diag.log(TAG, "archive export bundle files=${it.size}") }
    }

    private fun Album.toArchiveAlbum(
        tracks: List<Track>,
        bundleCovers: MutableMap<String, ByteArray>? = null,
    ): ArchiveAlbum {
        val coverFile = readCoverBytes(coverLocalPath)
        val cover = if (coverFile != null) {
            val mime = detectMime(coverFile)
            val hash = LibraryArchiveCodec.sha256Hex(coverFile)
            bundleCovers?.put(hash, coverFile)
            ArchiveCover(
                hash = hash,
                mime = mime,
                byteLength = coverFile.size,
                dataBase64 = if (bundleCovers == null) okio.ByteString.of(*coverFile).base64() else null,
            )
        } else {
            null
        }
        return ArchiveAlbum(
            albumKey = "$source:$bvid#$page",
            source = source,
            bvid = bvid,
            page = page,
            pageCount = pageCount,
            cidHint = cid,
            title = title,
            artist = artist,
            durationMs = durationMs,
            updatedAt = updatedAt,
            createdAt = createdAt,
            lastPlayedAt = lastPlayedAt,
            playCount = playCount,
            cover = cover,
            segments = tracks.sortedBy { it.startMs }.map { track ->
                ArchiveSegment(
                    id = track.uid.ifBlank { UUID.randomUUID().toString() },
                    startMs = track.startMs,
                    endMs = track.endMs.takeIf { it > track.startMs },
                    title = track.title,
                    sourceCid = track.sourceCid.takeIf { it > 0 },
                    sourcePage = track.sourcePage.takeIf { it > 0 },
                    sourceOffsetMs = track.sourceOffsetMs,
                )
            },
        )
    }

    private fun readCoverBytes(path: String?): ByteArray? {
        val file = path?.let(::File) ?: return null
        if (!file.isFile || file.length() !in 1L..MAX_COVER_BYTES.toLong()) return null
        return runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() && it.size <= MAX_COVER_BYTES }
    }

    private fun detectMime(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "image/png"
        bytes.size >= 12 && bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) -> "image/webp"
        else -> "image/jpeg"
    }

    // ------------------------------------------------------------------
    // 单 JSON 预览/导入（仅 album / segments 分享文件）
    // ------------------------------------------------------------------

    private suspend fun preview(text: String, mode: ArchiveImportMode): ArchivePreview {
        val parsed = codec.parse(text)
        requireShareImport(parsed, mode)
        return previewLibrary(parsed, mode)
    }

    suspend fun importArchive(text: String, mode: ArchiveImportMode): ArchiveImportReport {
        val parsed = codec.parse(text)
        requireShareImport(parsed, mode)
        return importParsed(
            library = parsed,
            settings = null,
            covers = emptyMap(),
            errors = emptyList(),
            mode = mode,
        )
    }

    private fun requireShareImport(archive: LibraryArchive, mode: ArchiveImportMode) {
        if (mode == ArchiveImportMode.REPLACE) {
            throw ArchiveFormatException("覆盖全库只支持从设置恢复整库 ZIP")
        }
        if (archive.kind == ArchiveKind.LIBRARY) {
            throw ArchiveFormatException("请使用完整的音乐库 ZIP")
        }
    }

    // ------------------------------------------------------------------
    // 目录 bundle 导出/导入
    // ------------------------------------------------------------------

    private fun List<ArchiveTreeEntry>.albumJson() =
        singleOrNull()?.takeIf { it.relativePath == ArchiveZip.ALBUM }?.bytes?.decodeToString()

    override suspend fun previewEntries(entries: List<ArchiveTreeEntry>, mode: ArchiveImportMode): ArchivePreview {
        entries.albumJson()?.let { return preview(it, mode) }
        return previewLibrary(bundleCodec.parseEntries(entries).library, mode)
    }

    override suspend fun importTreeEntries(
        entries: List<ArchiveTreeEntry>,
        mode: ArchiveImportMode,
    ): ArchiveImportReport {
        entries.albumJson()?.let { return importArchive(it, mode) }
        val contents = try {
            bundleCodec.parseEntries(entries)
        } catch (e: ArchiveFormatException) {
            return ArchiveImportReport(
                mode = mode,
                items = emptyList(),
                parseErrors = listOf(ArchiveParseError("", e.message ?: "bundle 校验失败")),
            )
        }
        val playlistWarnings = if (contents.playlists?.playlists.isNullOrEmpty()) {
            emptyList()
        } else {
            listOf(
                ArchiveParseError(
                    "playlists.json",
                    "当前版本还不支持导入歌单，已忽略 ${contents.playlists.playlists.size} 个歌单",
                ),
            )
        }
        return importParsed(
            library = contents.library,
            settings = contents.settings,
            covers = contents.covers,
            errors = playlistWarnings,
            mode = mode,
        )
    }

    private suspend fun previewLibrary(
        library: LibraryArchive,
        mode: ArchiveImportMode,
    ): ArchivePreview {
        val items = library.albums.map { album ->
            val offlineBvid = resolveBvidOffline(album)
            val existing = offlineBvid?.let {
                albumRepository.getAlbumBySourceKey(album.source, it, album.page)
            }
            val planned = when {
                mode == ArchiveImportMode.SEGMENTS_ONLY && existing == null -> ArchiveItemAction.SKIPPED
                existing == null -> ArchiveItemAction.CREATED
                mode == ArchiveImportMode.SEGMENTS_ONLY -> ArchiveItemAction.SEGMENTS_UPDATED
                else -> ArchiveItemAction.UPDATED
            }
            ArchivePreviewItem(
                albumKey = album.albumKey ?: displayKey(album),
                title = album.title ?: album.bvid ?: album.url.orEmpty(),
                segmentCount = album.segments?.size ?: 0,
                exists = existing != null,
                plannedAction = planned,
                note = if (album.segments == null) "未包含分曲：更新时保留原分曲" else null,
            )
        }
        return ArchivePreview(
            kind = library.kind,
            albumCount = library.albums.size,
            trackCount = library.albums.sumOf { it.segments?.size ?: 0 },
            items = items,
        )
    }

    private data class PreparedAlbum(
        val archive: ArchiveAlbum,
        val write: ArchiveAlbumWrite,
        val action: ArchiveItemAction,
    ) {
        fun result() = ArchiveItemResult(
            albumKey = archive.albumKey ?: "${write.album.source}:${write.album.bvid}#${write.album.page}",
            title = write.album.title,
            action = action,
            message = when {
                write.tracks == null -> "保留原分曲"
                write.tracks.isEmpty() -> "未分割"
                else -> "已写入 ${write.tracks.size} 首"
            },
        )
    }

    private suspend fun importParsed(
        library: LibraryArchive,
        settings: ArchiveSettingsDocument?,
        covers: Map<String, ByteArray>,
        errors: List<ArchiveParseError>,
        mode: ArchiveImportMode,
    ): ArchiveImportReport = importMutex.withLock {
        val replacing = mode == ArchiveImportMode.REPLACE
        val previous = if (replacing) albumRepository.albums.first() else null
        val prepared = ArrayList<PreparedAlbum>()
        val results = ArrayList<ArchiveItemResult>()
        val warnings = errors.toMutableList()
        var backupPath: String? = null

        suspend fun restoreCover(item: PreparedAlbum, id: Long) {
            try {
                applyCover(id, item.archive.cover, covers)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Diag.log(TAG, "cover restore failed album=$id", error)
                warnings += ArchiveParseError(displayKey(item.archive), "专辑已写入，封面恢复失败")
            }
        }

        for (archive in library.albums) {
            try {
                val item = prepareAlbum(archive, mode)
                if (item == null) {
                    results += itemResult(archive, ArchiveItemAction.SKIPPED, "本地没有这张专辑，或文件未包含分曲")
                } else if (replacing) {
                    prepared += item
                } else {
                    val id = commitAlbums(listOf(item.write), null).single()
                    results += item.result()
                    if (mode != ArchiveImportMode.SEGMENTS_ONLY) restoreCover(item, id)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Diag.log(TAG, "archive album preparation or write failed", error)
                results += itemResult(archive, ArchiveItemAction.FAILED, error.message ?: "专辑导入失败")
            }
        }

        if (previous != null) {
            val uniqueKeys = prepared.map { with(it.write.album) { Triple(source, bvid, page) } }.toSet()
            when {
                library.albums.isEmpty() ->
                    warnings += ArchiveParseError("", "归档没有专辑，已取消覆盖")
                results.isNotEmpty() || uniqueKeys.size != prepared.size ->
                    warnings += ArchiveParseError("", "归档存在无效或重复专辑，已取消覆盖")
                else -> {
                    // 只有完整备份已提交到磁盘，才会进入 Room 写事务。
                    backupPath = createAutoBackup()
                    val ids = commitAlbums(prepared.map { it.write }, previous)
                    prepared.zip(ids).forEach { (item, id) ->
                        results += item.result()
                        restoreCover(item, id)
                    }
                    if (settings != null) {
                        try {
                            applySettings(settings)
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (error: Exception) {
                            Diag.log(TAG, "settings restore failed", error)
                            warnings += ArchiveParseError("settings.json", "音乐库已恢复，部分设置写入失败")
                        }
                    }
                }
            }
        }

        ArchiveImportReport(mode, results, warnings, backupPath).also {
            Diag.log(TAG, "archive import DONE mode=$mode created=${it.createdCount} " +
                "updated=${it.updatedCount} failed=${it.failedCount} backup=${backupPath != null}")
        }
    }

    private suspend fun prepareAlbum(archive: ArchiveAlbum, mode: ArchiveImportMode): PreparedAlbum? {
        require(archive.source != LOCAL_ALBUM_SOURCE) { "请在本地导入中重新选择专辑文件夹" }
        val bvid = resolveBvidOffline(archive)
            ?: biliRepository.previewVideo(archive.url.orEmpty()).bvid
        val existing = albumRepository.getAlbumBySourceKey(archive.source, bvid, archive.page)
        if (mode == ArchiveImportMode.SEGMENTS_ONLY) {
            val segments = archive.segments ?: return null
            val album = existing ?: return null
            return PreparedAlbum(
                archive,
                ArchiveAlbumWrite(album, buildTracks(album, segments), tracksOnly = true),
                ArchiveItemAction.SEGMENTS_UPDATED,
            )
        }

        val base = existing ?: newAlbum(archive, bvid)
        val album = base.copy(
            title = archive.title ?: base.title,
            artist = archive.artist ?: base.artist,
            pageCount = archive.pageCount ?: base.pageCount,
            durationMs = archive.durationMs ?: base.durationMs,
            createdAt = archive.createdAt ?: base.createdAt,
            updatedAt = archive.updatedAt ?: base.updatedAt,
            lastPlayedAt = maxOf(base.lastPlayedAt ?: 0L, archive.lastPlayedAt ?: 0L).takeIf { it > 0L },
            playCount = maxOf(base.playCount, archive.playCount ?: 0),
        )
        val tracks = archive.segments?.let { buildTracks(album, it) }
        return PreparedAlbum(
            archive,
            ArchiveAlbumWrite(album, tracks),
            if (existing == null) ArchiveItemAction.CREATED else ArchiveItemAction.UPDATED,
        )
    }

    private suspend fun newAlbum(archive: ArchiveAlbum, bvid: String): Album {
        val info = biliRepository.previewVideo(bvid)
        val page = info.pages.firstOrNull { it.page == archive.page }
            ?: info.pages.firstOrNull()?.takeIf { archive.page == 1 }
            ?: throw ArchiveFormatException("视频没有第 ${archive.page} 个分 P")
        val duration = archive.durationMs ?: page.durationMs.takeIf { it > 0 } ?: info.durationMs
        if (page.cid <= 0 || duration <= 0) throw ArchiveFormatException("视频来源或时长无效")
        val title = if (archive.page > 1 && page.title.isNotBlank()) "${info.title} P${archive.page}" else info.title
        return Album(
            source = archive.source,
            bvid = info.bvid,
            cid = page.cid,
            page = archive.page,
            pageCount = info.pages.size,
            title = title,
            artist = info.ownerName,
            coverUrl = info.coverUrl,
            durationMs = duration,
        )
    }

    private fun buildTracks(album: Album, segments: List<ArchiveSegment>): List<Track> =
        segments.mapIndexed { index, segment ->
            val endMs = segment.endMs ?: segments.getOrNull(index + 1)?.startMs ?: album.durationMs
            if (endMs <= segment.startMs || endMs > album.durationMs) {
                throw ArchiveFormatException("第 ${index + 1} 首曲目的时间范围超出专辑时长")
            }
            Track(
                uid = segment.id.orEmpty(),
                albumId = album.id,
                index = index,
                title = segment.title ?: "曲目 ${index + 1}",
                startMs = segment.startMs,
                endMs = endMs,
                sourceCid = segment.sourceCid ?: 0L,
                sourcePage = segment.sourcePage ?: 0,
                sourceOffsetMs = segment.sourceOffsetMs,
            )
        }

    private suspend fun applyCover(albumId: Long, cover: ArchiveCover?, covers: Map<String, ByteArray>) {
        cover ?: return
        val bytes = if (cover.dataBase64 != null) {
            cover.dataBase64.filterNot { it.isWhitespace() }.decodeBase64()?.toByteArray()
        } else {
            covers[cover.hash]
        }
        if (bytes == null || bytes.isEmpty() || bytes.size > MAX_COVER_BYTES ||
            !LibraryArchiveCodec.sha256Hex(bytes).equals(cover.hash, ignoreCase = true)
        ) throw ArchiveFormatException("封面数据校验失败")
        if (!albumCoverRepository.replaceCover(albumRepository, albumId, bytes)) {
            throw IOException("无法写入本地封面")
        }
    }

    private suspend fun applySettings(settings: ArchiveSettingsDocument) {
        val quality = settings.audioQuality?.let { name ->
            runCatching { AudioQualityPreference.valueOf(name) }.getOrNull()
        }
        settings.darkTheme?.let { settingsRepository.setDarkTheme(it) }
        settings.diagnosticLogsEnabled?.let { settingsRepository.setDiagnosticLogsEnabled(it) }
        quality?.let { settingsRepository.setAudioQuality(it) }
    }

    // ------------------------------------------------------------------
    // 自动备份 / 工具
    // ------------------------------------------------------------------

    private suspend fun createAutoBackup(): String = withContext(Dispatchers.IO) {
        val root = backupDir ?: throw IOException("无法访问自动备份目录，已取消覆盖")
        if (!root.isDirectory && !root.mkdirs()) throw IOException("无法创建自动备份目录，已取消覆盖")
        val name = "biliaudio-backup-${timestampForFile()}-${UUID.randomUUID()}"
        val pending = File(root, ".$name")
        val target = File(root, name)
        if (!pending.mkdir()) throw IOException("无法创建自动备份，已取消覆盖")
        try {
            val entries = exportTreeEntries()
            bundleCodec.parseEntries(entries)
            for (entry in entries) {
                val file = File(pending, entry.relativePath)
                file.parentFile?.mkdirs()
                file.outputStream().use { stream ->
                    stream.write(entry.bytes)
                    stream.fd.sync()
                }
                if (!file.readBytes().contentEquals(entry.bytes)) throw IOException("自动备份校验失败")
            }
            if (!pending.renameTo(target)) throw IOException("无法提交自动备份，已取消覆盖")
            listBackups(root).sortedByDescending { it.lastModified() }
                .drop(10).forEach { it.deleteRecursively() }
            target.absolutePath
        } finally {
            if (pending.exists()) pending.deleteRecursively()
        }
    }

    override fun lastAutoBackupAt(): Long? = backupDir?.let { root ->
        listBackups(root).maxOfOrNull { it.lastModified() }
    }

    private fun listBackups(root: File): List<File> =
        root.listFiles { file -> file.isDirectory && file.name.startsWith("biliaudio-backup-") }.orEmpty().toList()

    private fun resolveBvidOffline(archiveAlbum: ArchiveAlbum): String? {
        archiveAlbum.bvid?.let { return it }
        val raw = archiveAlbum.url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return (BiliUrlParser.parse(raw) as? BiliUrlParser.VideoRef.Bvid)?.bvid
    }

    private fun displayKey(album: ArchiveAlbum): String =
        album.bvid?.let { "${album.source}:$it#${album.page}" } ?: album.url.orEmpty()

    private fun itemResult(album: ArchiveAlbum, action: ArchiveItemAction, message: String? = null): ArchiveItemResult =
        ArchiveItemResult(
            albumKey = album.albumKey ?: displayKey(album),
            title = album.title ?: album.bvid ?: album.url.orEmpty(),
            action = action,
            message = message,
        )

    private fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

    private fun timestampForFile(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
}

internal data class ArchiveAlbumWrite(
    val album: Album,
    val tracks: List<Track>?,
    val tracksOnly: Boolean = false,
)

private const val TAG = "Archive"
private const val MAX_COVER_BYTES = 2 * 1024 * 1024

/** 无封面仓库：用于不关心封面的测试/纯数据场景。 */
internal object NoopAlbumCoverRepository : AlbumCoverRepository {
    override suspend fun searchCovers(query: String) = emptyList<CoverCandidate>()
    override suspend fun fetchCoverBytes(url: String): ByteArray? = null
    override suspend fun saveAlbumCover(albumId: Long, bytes: ByteArray): String? = null
    override fun deleteAlbumCoverFile(path: String?) = Unit
}
