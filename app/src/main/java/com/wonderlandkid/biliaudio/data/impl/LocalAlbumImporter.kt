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
import com.wonderlandkid.biliaudio.data.repository.LocalLyricsImport
import com.wonderlandkid.biliaudio.data.repository.LyricsRepository
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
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

    private val resolver = context.contentResolver
    private val audioIndex = LocalAudioIndex(context)
    private val importLock = Mutex()

    suspend fun restoreFolderAccess(albumId: Long, tree: Uri) {
        importFolder(tree, expectedAlbumId = albumId)
    }

    suspend fun importFolder(tree: Uri): Result = importFolder(tree, expectedAlbumId = null)

    private suspend fun importFolder(tree: Uri, expectedAlbumId: Long?): Result = withContext(Dispatchers.IO) {
        importLock.withLock {
            val folderId = DocumentsContract.getTreeDocumentId(tree)
            val albumKey = stableId("${tree.authority}:$folderId")
            val existing = albums.getAlbumBySourceKey(LOCAL_ALBUM_SOURCE, albumKey, 1)
            require(expectedAlbumId == null || existing?.id == expectedAlbumId) { "请选择这张专辑原来的文件夹" }
            val alreadyGranted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            var saved = existing != null
            try {
                if (existing != null) {
                    val tracks = albums.getTracks(existing.id)
                    val stored = try {
                        audioIndex.read(albumKey)
                    } catch (_: JSONException) {
                        emptyMap()
                    }
                    if (tracks.any { stored[it.uid]?.let(Uri::parse)?.scheme != "content" }) {
                        val documents = listDocuments(tree, folderId).filter { it.extension in audioExtensions }
                        val urls = documents.associate { trackUid(albumKey, it) to it.uri.toString() }
                        require(tracks.all { it.uid in urls }) { "无法关联以前导入的曲目，请移除旧专辑后重新导入" }
                        audioIndex.write(albumKey, urls)
                    }
                    Diag.log("Import", "local album access restored id=${existing.id}")
                    return@withLock Result(existing.id, existing.title, tracks.size, true)
                }

                val documents = listDocuments(tree, folderId)
                val audio = documents.filter { it.extension in audioExtensions }
                require(audio.isNotEmpty()) { "所选文件夹没有 FLAC、MP3、M4A、AAC 或 WAV 曲目，请选择专辑目录" }
                val songs = audio.map {
                    ensureActive()
                    readSong(it)
                }.sortedWith(compareBy({ it.disc }, { it.number }, { it.document.name.lowercase(Locale.ROOT) }, { it.document.uri.toString() }))

                val cover = documents
                    .filter { it.extension in imageExtensions && it.stem.lowercase(Locale.ROOT) in coverNames }
                    .minByOrNull { coverNames.indexOf(it.stem.lowercase(Locale.ROOT)) }
                val folderPath = folderId.substringAfter(':').split('/').filter(String::isNotBlank)
                val folderName = resolver.query(
                    DocumentsContract.buildDocumentUriUsingTree(tree, folderId),
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null,
                )?.use { if (it.moveToFirst()) it.getString(0) else null }
                val title = songs.firstNotNullOfOrNull { it.album } ?: folderName ?: "本地专辑"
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
                saved = true
                val coverOk = cover != null || saveEmbeddedCover(id, songs)
                val lyricsOk = importSidecars(documents, songs, tracks)
                Diag.log("Import", "local album saved id=$id tracks=${tracks.size} coverOk=$coverOk lyricsOk=$lyricsOk")
                Result(id, title, tracks.size, metadataIncomplete = !coverOk || !lyricsOk)
            } finally {
                if (!saved && !alreadyGranted) {
                    runCatching { resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
            }
        }
    }

    private fun listDocuments(tree: Uri, folderId: String): List<Document> {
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
                    if (cursor.getString(2) != DocumentsContract.Document.MIME_TYPE_DIR) {
                        add(Document(name, DocumentsContract.buildDocumentUriUsingTree(tree, id)))
                    }
                }
            }
        } ?: throw IOException("无法读取专辑文件夹")
    }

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
                if (lyrics.getStored(track.uid) != null) return@mapNotNull null
                val raw = resolver.openInputStream(file.uri)?.use {
                    it.bufferedReader().readText().removePrefix("\uFEFF").trim()
                }.orEmpty()
                raw.takeIf(String::isNotBlank)?.let { LocalLyricsImport(track.uid, it, file.name) }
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

    private data class Document(val name: String, val uri: Uri) {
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
        fun trackUid(albumKey: String, document: Document) = stableId("$albumKey:${document.uri}")
        fun stableId(key: String) = UUID.nameUUIDFromBytes(key.encodeToByteArray()).toString()
        fun tagNumber(tag: String) = tag.substringBefore('/').trim().toIntOrNull()?.takeIf { it > 0 }
    }
}
