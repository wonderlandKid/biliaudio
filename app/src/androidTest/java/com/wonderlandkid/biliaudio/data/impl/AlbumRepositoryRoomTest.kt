package com.wonderlandkid.biliaudio.data.impl

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wonderlandkid.biliaudio.data.db.*
import com.wonderlandkid.biliaudio.data.model.*
import com.wonderlandkid.biliaudio.data.repository.BiliRepository
import com.wonderlandkid.biliaudio.data.repository.replaceCover
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlbumRepositoryRoomTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun invalidImageKeepsCurrentFileAndSuccessfulChangesRemoveOnlyReplacedFiles() = runBlocking {
        withDatabase { db ->
            val albums = AlbumRepositoryImpl(db, FakeBili())
            val id = albums.saveAlbumWithTracks(album("BV1GJ411x7h7", 111L, "A"), listOf(track("track-a")))
            val covers = AlbumCoverRepositoryImpl(context)
            val output = ByteArrayOutputStream()
            val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            image.compress(Bitmap.CompressFormat.PNG, 100, output)
            image.recycle()
            val bytes = output.toByteArray()

            assertTrue(covers.replaceCover(albums, id, bytes))
            val first = File(albums.getAlbum(id)!!.coverLocalPath!!)
            assertTrue(!covers.replaceCover(albums, id, byteArrayOf(0)))
            assertEquals(first.path, albums.getAlbum(id)!!.coverLocalPath)
            assertTrue(first.length() > 0)

            assertTrue(covers.replaceCover(albums, id, bytes))
            val second = File(albums.getAlbum(id)!!.coverLocalPath!!)
            assertTrue(!first.exists() && second.length() > 0)
            assertTrue(covers.replaceCover(albums, id, null))
            assertNull(albums.getAlbum(id)!!.coverLocalPath)
            assertTrue(!second.exists())
        }
    }

    @Test
    fun duplicateAndExplicitMoveKeepCoverAndLinkedData() = runBlocking {
        withDatabase { db ->
            val repo = AlbumRepositoryImpl(db, FakeBili(listOf(page(1, 111L, 180_000L)), 180_000L))
            val first = repo.importSegments("专辑A", segs(0L to "A", 60_000L to "B", 120_000L to "C"))
            val before = repo.getTracks(first.albumId)
            val cover = File(context.cacheDir, "cover.jpg").absolutePath
            assertTrue(repo.updateAlbumCover(first.albumId, cover))
            repo.markPlayed(first.albumId, before[0].id)
            val playlistId = link(db, first.albumId, before[1].uid)
            val playedAt = repo.getAlbum(first.albumId)!!.lastPlayedAt
            val again = repo.importSegments("改名", segs(0L to "A", 60_000L to "B", 120_000L to "C"))
            val album = repo.getAlbum(first.albumId)!!
            assertEquals(first.albumId, again.albumId)
            assertEquals(cover, album.coverLocalPath)
            assertEquals("改名", album.title)
            assertEquals(1, album.playCount)
            assertEquals(playedAt, album.lastPlayedAt)
            val same = repo.getTracks(first.albumId)
            assertSameTracks(before, same)
            assertLinked(db, playlistId, before[1].uid)
            repo.replaceTracks(
                first.albumId,
                listOf(same[0].copy(endMs = 65_000L), same[1].copy(startMs = 65_000L), same[2]),
            )
            val moved = repo.getTracks(first.albumId)
            assertSameTracks(before, moved)
            assertEquals(65_000L, moved[1].startMs)
            assertEquals(moved, repo.songs.first().map { it.track })
            assertEquals(cover, repo.getAlbum(first.albumId)!!.coverLocalPath)
            val resolved = PlaylistRepositoryImpl(db, repo).playlistWithTracks(playlistId).first()!!.tracks.single()
            assertEquals(before[1].uid, resolved.track.uid)
            assertLinked(db, playlistId, before[1].uid)
        }
    }

    @Test
    fun multiPageReorderAndChangedSourceCid() = runBlocking {
        withDatabase { db ->
            val bili = FakeBili(listOf(page(1, 111L, 100_000L, "P1"), page(2, 222L, 100_000L, "P2")), 200_000L)
            val repo = AlbumRepositoryImpl(db, bili)
            val first = repo.importMulti()
            val before = repo.getTracks(first.albumId)
            val p1 = before.single { it.sourceCid == 111L }
            val p2 = before.single { it.sourceCid == 222L }
            val playlistId = link(db, first.albumId, p1.uid)
            bili.pages = listOf(page(1, 222L, 100_000L, "P2"), page(2, 111L, 100_000L, "P1"))
            repo.importMulti()
            val after = repo.getTracks(first.albumId)
            assertEquals(listOf(222L, 111L), after.map { it.sourceCid })
            assertEquals(listOf(p2.uid, p1.uid), after.map { it.uid })
            assertEquals(listOf(p2.id, p1.id), after.map { it.id })
            val resolved = PlaylistRepositoryImpl(db, repo).playlistWithTracks(playlistId).first()!!.tracks.single()
            assertEquals(111L, resolved.track.sourceCid)
            bili.pages = listOf(page(1, 333L, 100_000L), page(2, 444L, 100_000L))
            repo.importMulti()
            assertTrue(repo.getTracks(first.albumId).none { it.uid == p1.uid || it.uid == p2.uid })
            assertTrue(PlaylistRepositoryImpl(db, repo).playlistWithTracks(playlistId).first()!!.tracks.isEmpty())
        }
    }

    @Test
    fun unsegmentedReimportKeepsExistingTracks() = runBlocking {
        withDatabase { db ->
            val bili = FakeBili(
                listOf(page(1, 111L, 120_000L), page(2, 222L, 180_000L)),
                300_000L,
            )
            val repo = AlbumRepositoryImpl(db, bili)
            val first = repo.importSegments("专辑A", segs(0L to "A", 60_000L to "B"))
            val before = repo.getTracks(first.albumId)

            val again = repo.importAlbum(AlbumImportRequest(bvidOrUrl = "BV1GJ411x7h7"))
            assertTrue(again is ImportResult.Success)
            val success = again as ImportResult.Success
            assertEquals(first.albumId, success.albumId)
            assertTrue(!first.updatedExisting && success.updatedExisting)
            assertEquals(2, success.trackCount)
            assertSameTracks(before, repo.getTracks(first.albumId))
        }
    }

    @Test
    fun singlePageImportUsesSelectedPageDuration() = runBlocking {
        withDatabase { db ->
            val bili = FakeBili(
                listOf(page(1, 111L, 120_000L), page(2, 222L, 180_000L)),
                300_000L,
            )
            val repo = AlbumRepositoryImpl(db, bili)
            val first = repo.importSegments("专辑A", segs(0L to "A", 60_000L to "B"))
            assertEquals(120_000L, repo.getAlbum(first.albumId)!!.durationMs)
            assertEquals(120_000L, repo.getTracks(first.albumId).last().endMs)

            bili.pages = listOf(page(1, 333L, 0L), page(2, 444L, 180_000L))
            val missingPageDuration = repo.importAlbum(
                AlbumImportRequest(bvidOrUrl = "BV17x411w7KC", segments = segs(0L to "A")),
            )
            assertTrue(missingPageDuration is ImportResult.Failure)
        }
    }

    @Test
    fun conflictingWritesRollBackWithoutCascadeOrWrongAlbum() = runBlocking {
        withDatabase { db ->
            val repo = AlbumRepositoryImpl(db, FakeBili())
            val albumA = album("BV1GJ411x7h7", 111L, "A")
            val idA = repo.saveAlbumWithTracks(albumA, listOf(track("track-a")))
            val playlistId = link(db, idA, "track-a")
            assertTrue(runCatching {
                repo.saveAlbumWithTracks(albumA.copy(id = 0L, title = "替换"), listOf(track("new-track")))
            }.isFailure)
            assertEquals(idA, repo.getAlbum(idA)?.id)
            assertEquals("track-a", repo.getTracks(idA).single().uid)
            assertLinked(db, playlistId, "track-a")
            val albumB = album("BV17x411w7KC", 222L, "B")
            assertTrue(runCatching { repo.saveAlbumWithTracks(albumB, listOf(track("track-a"))) }.isFailure)
            assertNull(repo.getAlbumBySourceKey("bilibili", "BV17x411w7KC", 1))
            assertEquals(1, repo.albums.first().size)
            assertEquals("track-a", repo.getTracks(idA).single().uid)
            assertEquals("track-a", db.playlistDao().getEntries(playlistId).single().trackUid)
        }
    }

    private suspend fun AlbumRepositoryImpl.importSegments(title: String, segments: List<SegmentSpec>) =
        importAlbum(AlbumImportRequest(bvidOrUrl = "BV1GJ411x7h7", albumTitle = title, segments = segments))
            as ImportResult.Success

    private suspend fun AlbumRepositoryImpl.importMulti() =
        importAlbum(AlbumImportRequest(bvidOrUrl = "BV1GJ411x7h7", mode = ImportMode.MULTI_PAGE))
            as ImportResult.Success

    private suspend fun withDatabase(test: suspend (AppDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try { test(db) } finally { db.close() }
    }

    private suspend fun link(db: AppDatabase, albumId: Long, uid: String): Long {
        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(name = "歌单", createdAt = 1L, updatedAt = 1L),
        )
        db.playlistDao().insertEntries(
            listOf(PlaylistEntryEntity(playlistId = playlistId, trackUid = uid, albumId = albumId, position = 0)),
        )
        db.trackStatsDao().upsert(
            TrackStatsEntity(trackUid = uid, albumId = albumId, playCount = 3, listenedMs = 45_000L, lastPlayedAt = 123L),
        )
        db.lyricsDao().upsert(
            StoredLyrics(trackUid = uid, rawLyrics = "[00:00]x", sourceType = LyricSourceType.LOCAL_FILE, sourceName = "x.lrc", updatedAtMs = 123L),
        )
        return playlistId
    }

    private suspend fun assertLinked(db: AppDatabase, playlistId: Long, uid: String) {
        assertEquals(uid, db.playlistDao().getEntries(playlistId).single().trackUid)
        assertEquals(3, db.trackStatsDao().getByUid(uid)?.playCount)
        val lyrics = db.lyricsDao().getByTrackUid(uid)
        assertEquals("x.lrc", lyrics?.sourceName)
        assertEquals(LyricSourceType.LOCAL_FILE, lyrics?.sourceType)
    }

    private fun assertSameTracks(expected: List<Track>, actual: List<Track>) {
        assertEquals(expected.map { it.id }, actual.map { it.id })
        assertEquals(expected.map { it.uid }, actual.map { it.uid })
    }

    private fun album(bvid: String, cid: Long, title: String) = Album(
        bvid = bvid, cid = cid, title = title, artist = "UP", coverUrl = "", durationMs = 100_000L,
    )

    private fun segs(vararg items: Pair<Long, String>) = items.map { SegmentSpec(it.first, it.second) }

    private fun page(page: Int, cid: Long, durationMs: Long, title: String = "P$page") =
        BiliPage(page = page, cid = cid, title = title, durationMs = durationMs)

    private fun track(uid: String) =
        Track(uid = uid, albumId = 0L, index = 0, title = uid, startMs = 0L, endMs = 100_000L)

    private class FakeBili(var pages: List<BiliPage> = emptyList(), var durationMs: Long = 0L) : BiliRepository {
        override suspend fun previewVideo(bvidOrUrl: String) = BiliVideoInfo(
            bvid = bvidOrUrl, aid = 1L, title = "视频标题", coverUrl = "",
            durationMs = durationMs, ownerName = "UP主", pages = pages,
        )
        override suspend fun searchVideos(keyword: String, page: Int) = emptyList<BiliVideoSearchItem>()
    }
}
