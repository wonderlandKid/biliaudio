package com.wonderlandkid.biliaudio.data.impl

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.AlbumWithTracks
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.HomeStatsMode
import com.wonderlandkid.biliaudio.data.model.ArchiveAlbum
import com.wonderlandkid.biliaudio.data.model.ArchiveFormatException
import com.wonderlandkid.biliaudio.data.model.ArchiveImportMode
import com.wonderlandkid.biliaudio.data.model.ArchiveKind
import com.wonderlandkid.biliaudio.data.model.ArchiveZip
import com.wonderlandkid.biliaudio.data.model.ArchiveTreeEntry
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.wonderlandkid.biliaudio.data.model.AudioQualityPreference
import com.wonderlandkid.biliaudio.data.model.BiliPage
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.BiliVideoSearchItem
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.LibraryArchive
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.CoverCandidate
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class LibraryArchiveRepositoryTest {

    private fun roundTrip(entries: List<ArchiveTreeEntry>, cache: File): List<ArchiveTreeEntry> {
        val output = ByteArrayOutputStream()
        ArchiveZip.write(entries) { output }
        return ArchiveZip.read(output.toByteArray().inputStream(), cache)
    }

    @Test
    fun invalidZipDoesNotOpenOrTruncateTheDestination() {
        val library = listOf("manifest.json", "library.json").map { ArchiveTreeEntry(it, byteArrayOf(1)) }
        val oversizedAlbum = ArchiveTreeEntry(ArchiveZip.ALBUM, ByteArray(8 * 1024 * 1024 + 1))
        for (entries in listOf(listOf(oversizedAlbum), library + ArchiveTreeEntry("bad.txt", byteArrayOf(1)))) {
            val failure = runCatching {
                ArchiveZip.write(entries) { error("校验失败前不应打开目标文件") }
            }.exceptionOrNull()
            assertTrue(failure is ArchiveFormatException)
        }
    }

    @Test
    fun `ZIP rejects a corrupt stored album even with an intact central directory`() {
        val cache = kotlin.io.path.createTempDirectory().toFile()
        val data = "album-payload".toByteArray()
        val out = ByteArrayOutputStream()
        val payloadOffset = ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("album.json").apply {
                method = ZipEntry.STORED
                size = data.size.toLong()
                crc = java.util.zip.CRC32().apply { update(data) }.value
            })
            val offset = out.size()
            zip.write(data)
            offset
        }
        val bytes = out.toByteArray()
        assertTrue(data.contentEquals(bytes.copyOfRange(payloadOffset, payloadOffset + data.size)))
        bytes[payloadOffset] = 0
        try {
            val error = runCatching { ArchiveZip.read(bytes.inputStream(), cache) }.exceptionOrNull()
            assertTrue(error is ArchiveFormatException && error.message == "ZIP 文件校验失败")
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun `invalid archives fail before import and remove temporary files`() {
        val cache = kotlin.io.path.createTempDirectory().toFile()
        fun zip(vararg paths: String): ByteArray {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { stream ->
                paths.forEach { path ->
                    stream.putNextEntry(ZipEntry(path))
                    stream.write(123)
                    stream.closeEntry()
                }
            }
            return output.toByteArray()
        }
        try {
            val valid = zip("album.json")
            for (bytes in listOf(
                "{}".toByteArray(), valid.copyOf(valid.size - 10), zip("../album.json"),
                zip("album.json", "library.json"), zip("manifest.json"),
                zip("manifest.json", "library.json", "covers/../../other"),
            )) {
                val error = runCatching { ArchiveZip.read(bytes.inputStream(), cache) }.exceptionOrNull()
                assertTrue(error is ArchiveFormatException)
                assertTrue(cache.listFiles()!!.isEmpty())
            }
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun `bundle export splits files and excludes inline cover`() = runBlocking {
        val fakes = fakes()
        fakes.seedWithCover()
        val entries = roundTrip(fakes.repository.exportTreeEntries(), fakes.backupDir)
        val paths = entries.map { it.relativePath }
        assertTrue(paths.contains("manifest.json"))
        assertTrue(paths.contains("library.json"))
        assertTrue(paths.contains("settings.json"))
        assertTrue(paths.any { it.startsWith("covers/") })

        val parsed = ArchiveBundleCodec(LibraryArchiveCodec()).parseEntries(entries)
        assertEquals(ArchiveKind.LIBRARY, parsed.library.kind)
        val cover = parsed.library.albums.single().cover
        assertNotNull(cover)
        assertNull(cover?.dataBase64)
        assertEquals(true, parsed.settings?.diagnosticLogsEnabled)
        assertNotNull(parsed.covers[cover!!.hash])
    }

    @Test
    fun `bundle merge creates album with tracks`() = runBlocking {
        val fakes = fakes()
        fakes.seed()
        val entries = roundTrip(fakes.repository.exportTreeEntries(), fakes.backupDir)
        fakes.albumRepo.clear()
        val preview = fakes.repository.previewEntries(entries, ArchiveImportMode.MERGE)
        assertEquals(ArchiveKind.LIBRARY, preview.kind)
        assertTrue(fakes.albumRepo.albumsFlow.value.isEmpty())
        val report = fakes.repository.importTreeEntries(entries, ArchiveImportMode.MERGE)
        assertEquals(1, report.createdCount)
        val album = fakes.albumRepo.albumsFlow.value.single()
        assertEquals("BV1GJ411x7h7", album.bvid)
        assertEquals(2, fakes.albumRepo.allTracks(album.id).size)
    }

    @Test
    fun `single album export and import keeps segments and custom cover`() = runBlocking {
        val fakes = fakes()
        val albumId = fakes.seedWithCover()
        val original = File(fakes.albumRepo.albumsFlow.value.single().coverLocalPath!!).readBytes()
        val json = fakes.repository.exportAlbumJson(albumId)!!
        fakes.albumRepo.clear()
        val entries = roundTrip(ArchiveZip.album(json), fakes.backupDir)
        assertEquals(ArchiveKind.ALBUM, fakes.repository.previewEntries(entries, ArchiveImportMode.MERGE).kind)
        val report = fakes.repository.importTreeEntries(entries, ArchiveImportMode.MERGE)
        assertEquals(1, report.createdCount)
        val album = fakes.albumRepo.albumsFlow.value.single()
        assertEquals(2, fakes.albumRepo.allTracks(album.id).size)
        assertEquals(fakes.cover.fixedPath, album.coverLocalPath)
        assertTrue(original.contentEquals(fakes.cover.saved.single()))
        val parsed = LibraryArchiveCodec().parse(json)
        assertEquals(ArchiveKind.ALBUM, parsed.kind)
    }

    @Test
    fun `merge with missing segments keeps existing and empty clears`() = runBlocking {
        val fakes = fakes()
        fakes.seed()
        val keepJson = """
            {"format":"biliaudio-library","version":3,"kind":"album",
             "albums":[{"bvid":"BV1GJ411x7h7","page":1,"title":"新标题"}]}
        """.trimIndent()
        fakes.repository.importTreeEntries(ArchiveZip.album(keepJson), ArchiveImportMode.MERGE)
        var album = fakes.albumRepo.albumsFlow.value.single()
        assertEquals("新标题", album.title)
        assertEquals(2, fakes.albumRepo.allTracks(album.id).size)

        val clearJson = """
            {"format":"biliaudio-library","version":3,"kind":"album",
             "albums":[{"bvid":"BV1GJ411x7h7","page":1,"segments":[]}]}
        """.trimIndent()
        fakes.repository.importTreeEntries(ArchiveZip.album(clearJson), ArchiveImportMode.MERGE)
        album = fakes.albumRepo.albumsFlow.value.single()
        assertTrue(fakes.albumRepo.allTracks(album.id).isEmpty())
    }

    @Test
    fun `segments only updates existing and skips missing`() = runBlocking {
        val fakes = fakes()
        fakes.seed()
        val json = """
            {"format":"biliaudio-library","version":3,"kind":"library","albums":[
              {"bvid":"BV1GJ411x7h7","page":1,"segments":[{"startMs":0,"title":"只有一首"}]},
              {"bvid":"BV1GJ411x7h7","page":2,"segments":[{"startMs":0,"title":"不存在"}]}
            ]}
        """.trimIndent()
        // 整库 library kind 不能走单 JSON 导入，改成逐个 album 文件场景：
        val single = """
            {"format":"biliaudio-library","version":3,"kind":"album","albums":[
              {"bvid":"BV1GJ411x7h7","page":1,"segments":[{"startMs":0,"title":"只有一首"}]}
            ]}
        """.trimIndent()
        val report = fakes.repository.importTreeEntries(ArchiveZip.album(single), ArchiveImportMode.SEGMENTS_ONLY)
        assertEquals(1, report.segmentsUpdatedCount)
        val album = fakes.albumRepo.albumsFlow.value.single()
        assertEquals("只有一首", fakes.albumRepo.allTracks(album.id).single().title)

        val missingPage = """
            {"format":"biliaudio-library","version":3,"kind":"album","albums":[
              {"bvid":"BV1GJ411x7h7","page":2,"segments":[{"startMs":0}]}
            ]}
        """.trimIndent()
        val missingReport = fakes.repository.importTreeEntries(ArchiveZip.album(missingPage), ArchiveImportMode.SEGMENTS_ONLY)
        assertEquals(1, missingReport.skippedCount)
    }

    @Test
    fun `single library kind json is rejected and replace bundles back up`() = runBlocking {
        val fakes = fakes()
        fakes.seed()
        val libraryJson = LibraryArchiveCodec().encode(
            LibraryArchive.create(kind = ArchiveKind.LIBRARY, albums = emptyList()),
        )
        val error = runCatching { fakes.repository.importTreeEntries(ArchiveZip.album(libraryJson), ArchiveImportMode.MERGE) }.exceptionOrNull()
        assertTrue(error is ArchiveFormatException)

        val entries = fakes.repository.exportTreeEntries()
        val report = fakes.repository.importTreeEntries(entries, ArchiveImportMode.REPLACE)
        assertEquals(1, report.updatedCount)
        assertEquals(1L, fakes.albumRepo.albumsFlow.value.single().id)
        assertNotNull(report.backupFilePath)
        assertTrue(File(report.backupFilePath!!).isDirectory)
    }

    @Test
    fun `bundle import applies settings only on replace`() = runBlocking {
        val fakes = fakes()
        fakes.seed()
        fakes.settingsRepo.setDarkTheme(true)
        val entries = fakes.repository.exportTreeEntries()
        fakes.settingsRepo.setDarkTheme(false)
        fakes.settingsRepo.setDiagnosticLogsEnabled(false)

        fakes.repository.importTreeEntries(entries, ArchiveImportMode.MERGE)
        assertEquals(false, fakes.settingsRepo.settings.value.darkTheme)

        fakes.repository.importTreeEntries(entries, ArchiveImportMode.REPLACE)
        assertEquals(true, fakes.settingsRepo.settings.value.darkTheme)
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    @Test
    fun `failed automatic backup leaves the existing library untouched`() = runBlocking {
        val fakes = fakes()
        val albumId = fakes.seed()
        val entries = fakes.repository.exportTreeEntries()
        val original = fakes.albumRepo.allTracks(albumId)
        assertTrue(fakes.backupDir.delete())
        fakes.backupDir.writeText("blocks directory creation")
        val result = runCatching { fakes.repository.importTreeEntries(entries, ArchiveImportMode.REPLACE) }
        assertTrue(result.isFailure)
        assertEquals(albumId, fakes.albumRepo.albumsFlow.value.single().id)
        assertEquals(original, fakes.albumRepo.allTracks(albumId))
    }

    @Test
    fun `a share file cannot replace the library`() = runBlocking {
        val fakes = fakes()
        val id = fakes.seed()
        val json = fakes.repository.exportAlbumJson(id)!!
        val entries = roundTrip(ArchiveZip.album(json), fakes.backupDir)
        val failure = runCatching { fakes.repository.importTreeEntries(entries, ArchiveImportMode.REPLACE) }
        assertTrue(failure.exceptionOrNull() is ArchiveFormatException)
        assertEquals(id, fakes.albumRepo.albumsFlow.value.single().id)
    }

    @Test
    fun `multi page sources survive bundle and share round trips`() = runBlocking {
        val fakes = fakes()
        val id = fakes.seed()
        val tracks = fakes.albumRepo.allTracks(id).mapIndexed { index, track ->
            track.copy(sourceCid = index + 101L, sourcePage = index + 1, sourceOffsetMs = 0)
        }
        fakes.albumRepo.replaceTracks(id, tracks)
        val tree = fakes.repository.exportTreeEntries()
        val share = fakes.repository.exportAlbumJson(id)!!
        for (restore in listOf<suspend () -> Unit>(
            { fakes.repository.importTreeEntries(tree, ArchiveImportMode.MERGE) },
            { fakes.repository.importTreeEntries(ArchiveZip.album(share), ArchiveImportMode.MERGE) },
        )) {
            fakes.albumRepo.clear()
            restore()
            val restored = fakes.albumRepo.allTracks(fakes.albumRepo.albumsFlow.value.single().id)
            assertEquals(tracks.map { Triple(it.sourceCid, it.sourcePage, it.sourceOffsetMs) },
                restored.map { Triple(it.sourceCid, it.sourcePage, it.sourceOffsetMs) })
        }
    }

    @Test
    fun `invalid implicit track end leaves both new and existing albums untouched`() = runBlocking {
        val fakes = fakes()
        val id = fakes.seed()
        val before = fakes.albumRepo.getAlbum(id)
        val beforeTracks = fakes.albumRepo.allTracks(id)
        val json = """
            {"format":"biliaudio-library","version":3,"kind":"album",
             "albums":[{"bvid":"BV1GJ411x7h7","page":1,"title":"改名","segments":[{"startMs":300000}]}]}
        """.trimIndent()
        assertEquals(1, fakes.repository.importTreeEntries(ArchiveZip.album(json), ArchiveImportMode.MERGE).failedCount)
        assertEquals(before, fakes.albumRepo.getAlbum(id))
        assertEquals(beforeTracks, fakes.albumRepo.allTracks(id))
        fakes.albumRepo.clear()
        assertEquals(1, fakes.repository.importTreeEntries(ArchiveZip.album(json), ArchiveImportMode.MERGE).failedCount)
        assertTrue(fakes.albumRepo.albumsFlow.value.isEmpty())
    }

    @Test
    fun `empty or unresolvable bundles cannot replace the library`() = runBlocking {
        val fakes = fakes()
        val id = fakes.seed()
        val codec = ArchiveBundleCodec()
        val unavailableAlbum = ArchiveAlbum(
            bvid = "BV1GJ411x7h7",
            page = 4,
        )
        for (albums in listOf(emptyList(), listOf(unavailableAlbum))) {
            val entries = codec.buildEntries(
                LibraryArchive.create(kind = ArchiveKind.LIBRARY, albums = albums),
                settings = null, playlists = null, coverBytes = emptyMap(),
            )
            val report = fakes.repository.importTreeEntries(entries, ArchiveImportMode.REPLACE)
            assertEquals(0, report.successCount)
            assertTrue(report.failedCount > 0)
            assertNull(report.backupFilePath)
            assertEquals(id, fakes.albumRepo.albumsFlow.value.single().id)
        }
    }

    private fun fakes(): Fakes {
        val settings = FakeSettingsRepository()
        val bili = FakeBiliRepository()
        val cover = FakeAlbumCoverRepository()
        val albumRepo = FakeAlbumRepository()
        val backupDir = createTempDir()
        val repo = LibraryArchiveRepositoryImpl(
            backupDir = backupDir,
            albumRepository = albumRepo,
            biliRepository = bili,
            settingsRepository = settings,
            albumCoverRepository = cover,
            commitAlbums = albumRepo::commitArchive,
        )
        return Fakes(repo, albumRepo, settings, bili, cover, backupDir)
    }

    private data class Fakes(
        val repository: LibraryArchiveRepositoryImpl,
        val albumRepo: FakeAlbumRepository,
        val settingsRepo: FakeSettingsRepository,
        val bili: FakeBiliRepository,
        val cover: FakeAlbumCoverRepository,
        val backupDir: File,
    )

    private suspend fun Fakes.seed(): Long {
        val album = Album(
            id = 1L,
            bvid = "BV1GJ411x7h7",
            cid = 1L,
            page = 1,
            pageCount = 1,
            title = "Abbey Road",
            artist = "The Beatles",
            coverUrl = "https://i1.hdslb.com/a.jpg",
            durationMs = 213_000L,
            playCount = 7,
        )
        albumRepo.seed(album, tracks(1L))
        return album.id
    }

    private suspend fun Fakes.seedWithCover(): Long {
        val id = seed()
        val coverFile = File(backupDir, "local-cover.jpg")
        coverFile.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte()))
        albumRepo.updateAlbum(albumRepo.albumsFlow.value.single().copy(coverLocalPath = coverFile.absolutePath))
        return id
    }

    private fun tracks(albumId: Long): List<Track> = listOf(
        Track(id = albumId * 100, uid = UUID.randomUUID().toString(), albumId = albumId, index = 0, title = "一", startMs = 0, endMs = 100_000),
        Track(id = albumId * 100 + 1, uid = UUID.randomUUID().toString(), albumId = albumId, index = 1, title = "二", startMs = 100_000, endMs = 213_000),
    )

    private fun createTempDir(): File = java.nio.file.Files.createTempDirectory("biliaudio-archive-test").toFile()

    private class FakeSettingsRepository : SettingsRepository {
        private val _settings = MutableStateFlow(AppSettings(diagnosticLogsEnabled = true))
        override val settings: StateFlow<AppSettings> = _settings.asStateFlow()
        override suspend fun setAudioQuality(preference: AudioQualityPreference) {
            _settings.value = _settings.value.copy(audioQuality = preference)
        }
        override suspend fun setDarkTheme(dark: Boolean?) {
            _settings.value = _settings.value.copy(darkTheme = dark)
        }
        override suspend fun setDiagnosticLogsEnabled(enabled: Boolean) {
            _settings.value = _settings.value.copy(diagnosticLogsEnabled = enabled)
        }
        override suspend fun setHomeStatsMode(mode: HomeStatsMode) {
            _settings.value = _settings.value.copy(homeStatsMode = mode)
        }
        override suspend fun setDesktopLyricsEnabled(enabled: Boolean) {
            _settings.value = _settings.value.copy(desktopLyricsEnabled = enabled)
        }
        override suspend fun setDesktopLyricsLocked(locked: Boolean) {
            _settings.value = _settings.value.copy(desktopLyricsLocked = locked)
        }
        override suspend fun setDesktopLyricsPosition(xFraction: Float?, yFraction: Float?) {
            _settings.value = _settings.value.copy(
                desktopLyricsXFraction = xFraction,
                desktopLyricsYFraction = yFraction,
            )
        }
    }

    private class FakeBiliRepository : BiliRepository {
        override suspend fun previewVideo(bvidOrUrl: String): BiliVideoInfo {
            val bvid = if (bvidOrUrl.startsWith("BV")) bvidOrUrl else "BV1GJ411x7h7"
            return BiliVideoInfo(
                bvid = bvid,
                aid = 1L,
                title = "视频标题",
                coverUrl = "https://i1.hdslb.com/b.jpg",
                durationMs = 213_000L,
                ownerName = "UP主",
                pages = (1..3).map { page -> BiliPage(page = page, cid = page.toLong(), title = "P$page", durationMs = 213_000L) },
            )
        }
        override suspend fun searchVideos(keyword: String, page: Int): List<BiliVideoSearchItem> = emptyList()
    }

    private class FakeAlbumCoverRepository : AlbumCoverRepository {
        val saved = mutableListOf<ByteArray>()
        val fixedPath = "/fake/covers/album-cover.jpg"
        override suspend fun searchCovers(query: String) = emptyList<CoverCandidate>()
        override suspend fun fetchCoverBytes(url: String): ByteArray? = null
        override suspend fun saveAlbumCover(albumId: Long, bytes: ByteArray): String? {
            saved += bytes
            return fixedPath
        }
        override fun deleteAlbumCoverFile(path: String?) = Unit
    }

    private class FakeAlbumRepository : AlbumRepository {
        val albumsFlow = MutableStateFlow<List<Album>>(emptyList())
        private val tracksFlow = MutableStateFlow<Map<Long, List<Track>>>(emptyMap())
        private var nextId = 10L

        fun seed(album: Album, tracks: List<Track>) {
            albumsFlow.value = albumsFlow.value.filterNot { it.id == album.id } + album
            tracksFlow.value = tracksFlow.value + (album.id to tracks)
        }

        fun clear() {
            albumsFlow.value = emptyList()
            tracksFlow.value = emptyMap()
        }

        fun allTracks(albumId: Long): List<Track> = tracksFlow.value[albumId].orEmpty()

        override val albums: Flow<List<Album>> = albumsFlow
        override val songs: Flow<List<TrackWithAlbum>> =
            combine(albumsFlow, tracksFlow) { albums, tracks ->
                albums.flatMap { album -> tracks[album.id].orEmpty().map { TrackWithAlbum(it, album) } }
            }
        override val recentAlbums: Flow<List<Album>> = albumsFlow

        override fun albumWithTracks(albumId: Long): Flow<AlbumWithTracks?> =
            combine(albumsFlow, tracksFlow) { albums, tracks ->
                albums.firstOrNull { it.id == albumId }?.let { AlbumWithTracks(it, tracks[albumId].orEmpty()) }
            }

        override suspend fun getAlbum(albumId: Long): Album? = albumsFlow.value.firstOrNull { it.id == albumId }
        override suspend fun getAlbumBySourceKey(source: String, bvid: String, page: Int): Album? =
            albumsFlow.value.firstOrNull { it.source == source && it.bvid == bvid && it.page == page }
        override suspend fun trackOrders(albumIds: Set<Long>): Map<Long, List<String>> = error("unexpected queue lookup")
        override suspend fun getTracks(albumId: Long): List<Track> = tracksFlow.value[albumId].orEmpty()
        override suspend fun getTrack(trackId: Long): Track? = tracksFlow.value.values.flatten().firstOrNull { it.id == trackId }

        override suspend fun saveAlbumWithTracks(album: Album, tracks: List<Track>): Long {
            val id = if (album.id > 0) album.id else nextId++
            albumsFlow.value = albumsFlow.value.filterNot { it.id == id } + album.copy(id = id)
            tracksFlow.value = tracksFlow.value + (id to tracks.mapIndexed { index, track ->
                track.copy(albumId = id, index = index, uid = track.uid.ifBlank { UUID.randomUUID().toString() })
            })
            return id
        }

        override suspend fun updateAlbum(album: Album) {
            albumsFlow.value = albumsFlow.value.map { if (it.id == album.id) album else it }
        }

        override suspend fun updateAlbumInfo(albumId: Long, title: String, artist: String): Boolean {
            val album = getAlbum(albumId) ?: return false
            updateAlbum(album.copy(title = title, artist = artist))
            return true
        }

        override suspend fun updateAlbumCover(albumId: Long, coverLocalPath: String?): Boolean {
            if (albumsFlow.value.none { it.id == albumId }) return false
            albumsFlow.value = albumsFlow.value.map { if (it.id == albumId) it.copy(coverLocalPath = coverLocalPath) else it }
            return true
        }

        override suspend fun replaceTracks(albumId: Long, tracks: List<Track>) {
            tracksFlow.value = tracksFlow.value + (albumId to tracks.mapIndexed { index, track ->
                track.copy(albumId = albumId, index = index, uid = track.uid.ifBlank { UUID.randomUUID().toString() })
            })
        }

        suspend fun commitArchive(writes: List<ArchiveAlbumWrite>, previous: List<Album>?): List<Long> {
            if (previous != null) {
                val retainedIds = writes.map { it.album.id }.toSet()
                previous.filterNot { it.id in retainedIds }.forEach { deleteAlbum(it.id) }
            }
            return writes.map { write ->
                val album = write.album
                when {
                    write.tracksOnly -> album.id.also { replaceTracks(it, checkNotNull(write.tracks)) }
                    write.tracks != null || album.id == 0L -> saveAlbumWithTracks(album, write.tracks.orEmpty())
                    else -> album.id.also { updateAlbum(album) }
                }
            }
        }

        override suspend fun deleteAlbum(albumId: Long) {
            albumsFlow.value = albumsFlow.value.filterNot { it.id == albumId }
            tracksFlow.value = tracksFlow.value - albumId
        }

        override suspend fun markPlayed(albumId: Long, trackId: Long) = Unit
        override fun searchSongs(query: String): Flow<List<TrackWithAlbum>> = songs
        override fun searchAlbums(query: String): Flow<List<Album>> = albumsFlow

        override suspend fun importAlbum(request: AlbumImportRequest): ImportResult {
            val bvid = if (request.bvidOrUrl.startsWith("BV")) request.bvidOrUrl else "BV1GJ411x7h7"
            val duration = 213_000L
            val newAlbum = Album(
                id = 0,
                bvid = bvid,
                cid = 1L,
                page = request.page,
                pageCount = 3,
                title = request.albumTitle ?: "视频标题",
                artist = request.artist ?: "UP主",
                coverUrl = "https://i1.hdslb.com/b.jpg",
                durationMs = duration,
            )
            val newTracks = request.segments.mapIndexed { index, segment ->
                Track(
                    id = 0,
                    albumId = 0,
                    index = index,
                    title = segment.title,
                    startMs = segment.startMs,
                    endMs = request.segments.getOrNull(index + 1)?.startMs ?: duration,
                )
            }
            val id = saveAlbumWithTracks(newAlbum, newTracks)
            return ImportResult.Success(id, newAlbum.title, newTracks.size)
        }
    }
}
