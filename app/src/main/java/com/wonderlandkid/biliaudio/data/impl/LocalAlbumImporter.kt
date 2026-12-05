package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.LOCAL_ALBUM_SOURCE
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.lyrics.lyricsOwnKey
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale
import java.util.UUID

/** 设备专用的 SAF 引用，不进入音乐库归档。 */
internal class LocalAudioIndex(context: Context) {
    private val directory = File(context.noBackupFilesDir, "local_audio")

    fun read(albumKey: String): Map<String, String> = synchronized(lock) {
        val index = try {
            JSONObject(file(albumKey).readFully().decodeToString())
        } catch (_: FileNotFoundException) {
            return@synchronized emptyMap()
        }
        index.keys().asSequence().associateWith { index.getString(it) }
    }

    fun write(albumKey: String, urls: Map<String, String>) = synchronized(lock) {
        check(directory.isDirectory || directory.mkdirs()) { "无法保存本地音频索引" }
        val file = file(albumKey)
        val stream = file.startWrite()
        try {
            stream.write(JSONObject(urls).toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun file(albumKey: String) =
        AtomicFile(File(directory, "${UUID.fromString(albumKey)}.json"))

    private companion object {
        // AtomicFile 要求调用方同步，播放器与导入器使用不同的索引实例。
        val lock = Any()
    }
}

class LocalAlbumImporter(
    private val context: Context,
    private val albums: AlbumRepository,
    private val covers: AlbumCoverRepository,
    private val lyrics: LyricsRepository,
) {
    data class Result(
        val albumId: Long,
        val title: String,
        val trackCount: Int,
        val alreadyImported: Boolean = false,
        val metadataIncomplete: Boolean = false,
    )

    /** 一张专辑导入失败时保留名称，便于批量导入后逐条说明。 */
    data class Failure(val folderName: String, val message: String)

    /**
     * 选择专辑文件夹时 [albums] 只有一项；选择艺术家文件夹时每张专辑一项。
     * [skippedFolders] 是艺术家文件夹下没有音频的子文件夹数量。
     */
    data class FolderResult(
        val albums: List<Result>,
        val isArtistFolder: Boolean = false,
        val skippedFolders: Int = 0,
        val failures: List<Failure> = emptyList(),
    ) {
        val importedCount: Int get() = albums.count { !it.alreadyImported }
        val existingCount: Int get() = albums.count { it.alreadyImported }
    }

    private val resolver = context.contentResolver
    private val audioIndex = LocalAudioIndex(context)
    private val importLock = Mutex()

    /** 重新授权专辑或其艺术家文件夹；索引会改写到本次选择的树，避免旧树失效。 */
    suspend fun restoreFolderAccess(albumId: Long, tree: Uri) {
        withContext(Dispatchers.IO) {
            importLock.withLock {
                val album = albums.getAlbum(albumId)?.takeIf { it.source == LOCAL_ALBUM_SOURCE }
                    ?: throw IllegalArgumentException("这张专辑不是本地专辑")
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val rootKey = stableId("${tree.authority}:$rootId")
                val folderId = if (rootKey == album.bvid) {
                    rootId
                } else {
                    listChildren(tree, rootId).firstOrNull { child ->
                        child.isDirectory &&
                            stableId("${tree.authority}:${child.documentId}") == album.bvid
                    }?.documentId ?: throw IllegalArgumentException("请选择这张专辑或其艺术家文件夹")
                }
                val alreadyGranted = persistPermission(tree)
                try {
                    restoreAlbumIndex(tree, folderId, album)
                } catch (error: Exception) {
                    if (!alreadyGranted) releasePermission(tree)
                    throw error
                }
            }
        }
    }

    /** 选择专辑文件夹导入一张专辑，选择艺术家文件夹导入其中的各张专辑。 */
    suspend fun importFolder(tree: Uri): FolderResult = withContext(Dispatchers.IO) {
        importLock.withLock {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val alreadyGranted = persistPermission(tree)
            var savedAny = false
            try {
                val children = listChildren(tree, rootId)
                val rootDocuments = children.filterNot { it.isDirectory }
                if (rootDocuments.any { it.extension in audioExtensions }) {
                    val album = importAlbum(tree, rootId, rootDocuments)
                    savedAny = true
                    return@withLock FolderResult(listOf(album))
                }

                val folders = children.filter { it.isDirectory }
                require(folders.isNotEmpty()) { "所选文件夹没有音频，也不是艺术家文件夹" }
                val results = ArrayList<Result>()
                val failures = ArrayList<Failure>()
                var skipped = 0
                for (folder in folders) {
                    val documents = try {
                        listDocuments(tree, folder.documentId)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        failures += Failure(folder.name, error.message ?: "无法读取文件夹")
                        continue
                    }
                    if (documents.none { it.extension in audioExtensions }) {
                        skipped++
                        continue
                    }
                    try {
                        results += importAlbum(tree, folder.documentId, documents)
                        savedAny = true
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Diag.log("Import", "local artist album failed folder=${folder.name} type=${error.javaClass.simpleName}")
                        failures += Failure(folder.name, error.message ?: "专辑导入失败")
                    }
                }
                when {
                    results.isNotEmpty() -> {
                        Diag.log(
                            "Import",
                            "local folder imported=${results.size} skipped=$skipped failures=${failures.size}",
                        )
                        FolderResult(
                            albums = results,
                            isArtistFolder = true,
                            skippedFolders = skipped,
                            failures = failures,
                        )
                    }

                    failures.isNotEmpty() -> throw IOException("未能导入任何专辑：${failures.first().message}")
                    else -> throw IllegalArgumentException(
                        "所选文件夹没有 FLAC、MP3、M4A、AAC 或 WAV 曲目，请选择专辑或艺术家文件夹",
                    )
                }
            } finally {
                if (!savedAny && !alreadyGranted) releasePermission(tree)
            }
        }
    }

    private suspend fun importAlbum(
        tree: Uri,
        folderId: String,
        documents: List<Document>,
    ): Result {
        val albumKey = stableId("${tree.authority}:$folderId")
        val existing = albums.getAlbumBySourceKey(LOCAL_ALBUM_SOURCE, albumKey, 1)
        if (existing != null) {
            restoreAlbumIndex(tree, folderId, existing)
            return Result(existing.id, existing.title, albums.getTracks(existing.id).size, true)
        }

        val audio = documents.filter { it.extension in audioExtensions }
        require(audio.isNotEmpty()) { "所选文件夹没有音频" }
        val songs = audio.map {
            currentCoroutineContext().ensureActive()
            readSong(it)
        }.let(::sortSongs)

        val cover = documents
            .filter { it.extension in imageExtensions && it.stem.lowercase(Locale.ROOT) in coverNames }
            .minByOrNull { coverNames.indexOf(it.stem.lowercase(Locale.ROOT)) }
        val folderPath = folderId.substringAfter(':').split('/').filter(String::isNotBlank)
        val title = songs.firstNotNullOfOrNull { it.album } ?: folderName(tree, folderId) ?: "本地专辑"
        val artist = songs.firstNotNullOfOrNull { it.albumArtist }
            ?: songs.firstNotNullOfOrNull { it.artist }
            ?: folderPath.getOrNull(folderPath.lastIndex - 1)
            ?: "未知艺术家"

        var position = 0L
        val tracks = songs.mapIndexed { index, song ->
            Track(
                uid = trackUid(albumKey, song.document),
                albumId = 0L,
                index = index,
                title = song.title,
                startMs = position,
                endMs = position + song.duration,
                sourceOffsetMs = 0L,
            ).also { position = it.endMs }
        }
        val album = Album(
            source = LOCAL_ALBUM_SOURCE,
            bvid = albumKey,
            cid = 0L,
            title = title,
            artist = artist,
            coverUrl = cover?.uri?.toString().orEmpty(),
            durationMs = position,
        )
        // 先发布音频引用，Room 的专辑写入失败时不会留下指向缺失索引的专辑。
        audioIndex.write(albumKey, tracks.zip(songs).associate { (track, song) ->
            track.uid to song.document.uri.toString()
        })
        val id = albums.saveAlbumWithTracks(album, tracks)
        val coverOk = cover != null || saveEmbeddedCover(id, songs)
        val lyricsOk = importSidecars(documents, songs, tracks)
        Diag.log(
            "Import",
            "local album saved id=$id folderId=$folderId tracks=${tracks.size} coverOk=$coverOk lyricsOk=$lyricsOk",
        )
        return Result(id, title, tracks.size, metadataIncomplete = !coverOk || !lyricsOk)
    }

    /** 重新授权后总是改写索引：旧索引可能来自艺术家文件夹的树，不能继续使用。 */
    private suspend fun restoreAlbumIndex(tree: Uri, folderId: String, album: Album) {
        val tracks = albums.getTracks(album.id).sortedBy { it.index }
        val documents = listDocuments(tree, folderId).filter { it.extension in audioExtensions }
        val direct = documents.associate { trackUid(album.bvid, it) to it.uri.toString() }
        if (tracks.all { it.uid in direct }) {
            audioIndex.write(album.bvid, direct)
        } else {
            // v0.94 之前曲目 UID 取文档 URI（含树根）；换树重新授权时按曲序回退匹配。
            val songs = sortSongs(documents.map(::readSong))
            require(songs.size == tracks.size) { "无法关联以前导入的曲目，请移除旧专辑后重新导入" }
            val legacy = tracks.zip(songs).associate { (track, song) -> track.uid to song.document.uri.toString() }
            audioIndex.write(album.bvid, legacy)
            Diag.log("Import", "local album access restored via track order id=${album.id} folderId=$folderId")
            return
        }
        Diag.log("Import", "local album access restored id=${album.id} folderId=$folderId")
    }

    private fun sortSongs(songs: List<Song>): List<Song> = songs.sortedWith(
        compareBy(
            { it.disc },
            { it.number },
            { it.document.name.lowercase(Locale.ROOT) },
            { it.document.documentId },
        ),
    )

    private fun persistPermission(tree: Uri): Boolean {
        val alreadyGranted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return alreadyGranted
    }

    private fun releasePermission(tree: Uri) {
        runCatching {
            resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun listDocuments(tree: Uri, folderId: String): List<Document> =
        listChildren(tree, folderId).filterNot { it.isDirectory }

    private fun listChildren(tree: Uri, folderId: String): List<Document> {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId)
        return resolver.query(children, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    add(
                        Document(
                            name = name,
                            documentId = id,
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                            isDirectory = cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                        ),
                    )
                }
            }
        } ?: throw IOException("无法读取文件夹")
    }

    private fun folderName(tree: Uri, folderId: String): String? = resolver.query(
        DocumentsContract.buildDocumentUriUsingTree(tree, folderId),
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun readSong(document: Document): Song {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, document.uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf(String::isNotBlank)
            val duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(duration != null && duration > 0L)
            return Song(
                document = document,
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?: trackPrefix.replace(document.stem, "").ifBlank { document.stem },
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                duration = duration,
                disc = tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.let(::tagNumber) ?: 1,
                number = tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.let(::tagNumber)
                    ?: trackPrefix.find(document.stem)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Int.MAX_VALUE,
            )
        } catch (error: Exception) {
            throw IOException("无法读取曲目：${document.name}", error)
        } finally {
            retriever.release()
        }
    }

    private suspend fun saveEmbeddedCover(albumId: Long, songs: List<Song>): Boolean = optionalMetadata("cover") {
        for (song in songs) {
            val retriever = MediaMetadataRetriever()
            val bytes = try {
                retriever.setDataSource(context, song.document.uri)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            } ?: continue
            val path = covers.saveAlbumCover(albumId, bytes) ?: continue
            albums.updateAlbumCover(albumId, path)
            break
        }
    }

    private suspend fun importSidecars(documents: List<Document>, songs: List<Song>, tracks: List<Track>): Boolean =
        optionalMetadata("lyrics") {
            val byName = documents.filter { it.extension == "lrc" }.groupBy { it.stem.lowercase(Locale.ROOT) }
            val entries = songs.zip(tracks).mapNotNull { (song, track) ->
                val matches = byName[song.document.stem.lowercase(Locale.ROOT)].orEmpty()
                val file = matches.firstOrNull { it.stem == song.document.stem } ?: matches.singleOrNull()
                    ?: return@mapNotNull null
                if (lyrics.getStored(track.lyricsOwnKey()) != null) return@mapNotNull null
                val raw = resolver.openInputStream(file.uri)?.use {
                    it.bufferedReader().readText().removePrefix("\uFEFF").trim()
                }.orEmpty()
                raw.takeIf(String::isNotBlank)?.let { LocalLyricsImport(track.lyricsOwnKey(), it, file.name) }
            }
            if (entries.isNotEmpty()) lyrics.importLocal(entries)
        }

    private suspend fun optionalMetadata(kind: String, save: suspend () -> Unit): Boolean = try {
        save()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Diag.log("Import", "local $kind failed type=${error.javaClass.simpleName}")
        false
    }

    private data class Document(
        val name: String,
        val documentId: String,
        val uri: Uri,
        val isDirectory: Boolean = false,
    ) {
        val extension: String get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val stem: String get() = name.substringBeforeLast('.')
    }

    private data class Song(
        val document: Document,
        val title: String,
        val album: String?,
        val artist: String?,
        val albumArtist: String?,
        val duration: Long,
        val disc: Int,
        val number: Int,
    )

    private companion object {
        val audioExtensions = setOf("flac", "mp3", "m4a", "aac", "wav")
        val imageExtensions = setOf("jpg", "jpeg", "png", "webp")
        val coverNames = listOf("cover", "folder", "front", "album")
        val trackPrefix = Regex("""^(\d+)\s*[_ .-]+\s*""")
        // 用文档 ID 而不是树 URI，艺术家文件夹和专辑文件夹两种入口得到同一曲目 UID。
        fun trackUid(albumKey: String, document: Document) = stableId("$albumKey:${document.documentId}")
        fun stableId(key: String) = UUID.nameUUIDFromBytes(key.encodeToByteArray()).toString()
        fun tagNumber(tag: String) = tag.substringBefore('/').trim().toIntOrNull()?.takeIf { it > 0 }
    }
}
