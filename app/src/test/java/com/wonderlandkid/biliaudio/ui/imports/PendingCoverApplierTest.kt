package com.wonderlandkid.biliaudio.ui.imports

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.AlbumImportRequest
import com.wonderlandkid.biliaudio.data.model.AlbumWithTracks
import com.wonderlandkid.biliaudio.data.model.ImportResult
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.repository.AlbumCoverRepository
import com.wonderlandkid.biliaudio.data.repository.CoverCandidate
import com.wonderlandkid.biliaudio.data.repository.replaceCover
import com.wonderlandkid.biliaudio.data.repository.AlbumRepository
import com.wonderlandkid.biliaudio.ui.components.CoverPick
import com.wonderlandkid.biliaudio.ui.components.applyCoverSelection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingCoverApplierTest {

    @Test
    fun `相册或网络图片先预览再保存同一份数据`() = runTest {
        val covers = FakeAlbumCoverRepository()
        val albums = FakeAlbumRepository()
        val bytes = byteArrayOf(1, 2, 3)

        val pick = CoverPick.Image(bytes)
        val draft = VideoImportState(pendingCover = pick)
        assertTrue(draft.pendingCoverModel === bytes)
        assertTrue(covers.saved.isEmpty())
        assertNull(applyCoverSelection(7L, draft.pendingCover, covers, albums))

        assertEquals(1, covers.saved.size)
        assertEquals(7L, covers.saved.single().first)
        assertTrue(covers.saved.single().second.contentEquals(bytes))
        assertEquals(listOf(7L to "/covers/album-7.jpg"), albums.coverUpdates)
    }

    @Test
    fun `本地封面保存失败时不写专辑`() = runTest {
        val covers = FakeAlbumCoverRepository(savePath = null)
        val albums = FakeAlbumRepository()

        assertTrue(!covers.replaceCover(albums, 7L, byteArrayOf(1)))
        assertTrue(albums.coverUpdates.isEmpty())
    }

    @Test
    fun `待应用封面为空时不做任何操作`() = runTest {
        val covers = FakeAlbumCoverRepository()
        val albums = FakeAlbumRepository()

        val error = applyCoverSelection(
            albumId = 7L,
            pick = null,
            albumCoverRepository = covers,
            albumRepository = albums,
        )

        assertNull(error)
        assertTrue(covers.saved.isEmpty())
        assertTrue(albums.coverUpdates.isEmpty())
    }

    @Test
    fun `恢复原封面清空自定义封面路径`() = runTest {
        val covers = FakeAlbumCoverRepository()
        val albums = FakeAlbumRepository()

        val error = applyCoverSelection(
            albumId = 7L,
            pick = CoverPick.RestoreBilibili,
            albumCoverRepository = covers,
            albumRepository = albums,
        )

        assertNull(error)
        assertEquals(listOf(7L to null), albums.coverUpdates)
        assertTrue(covers.saved.isEmpty())
    }

    @Test
    fun `恢复原封面写库失败返回提示`() = runTest {
        val covers = FakeAlbumCoverRepository()
        val albums = FakeAlbumRepository(updateError = IllegalStateException("写库失败"))

        val error = applyCoverSelection(
            albumId = 7L,
            pick = CoverPick.RestoreBilibili,
            albumCoverRepository = covers,
            albumRepository = albums,
        )

        assertEquals("封面设置失败：写库失败", error)
    }

    @Test
    fun failedUpdateRemovesOnlyNewFile() = runTest {
        val covers = FakeAlbumCoverRepository()
        val albums = FakeAlbumRepository(updateError = IllegalStateException("写库失败"))
        val result = runCatching { covers.replaceCover(albums, 7L, byteArrayOf(1)) }
        assertEquals("写库失败", result.exceptionOrNull()?.message)
        assertEquals(listOf("/covers/album-7.jpg"), covers.deleted)
    }

    private class FakeAlbumCoverRepository(
        private val savePath: String? = "/covers/album-7.jpg",
    ) : AlbumCoverRepository {
        val saved = mutableListOf<Pair<Long, ByteArray>>()

        override suspend fun searchCovers(query: String) = emptyList<CoverCandidate>()
        override suspend fun fetchCoverBytes(url: String): ByteArray? = null

        override suspend fun saveAlbumCover(albumId: Long, bytes: ByteArray): String? {
            saved += albumId to bytes
            return savePath
        }

        val deleted = mutableListOf<String>()
        override fun deleteAlbumCoverFile(path: String?) {
            if (path != null) deleted += path
        }
    }

    private class FakeAlbumRepository(
        private val updateError: Throwable? = null,
    ) : AlbumRepository {
        val coverUpdates = mutableListOf<Pair<Long, String?>>()
        override val albums: Flow<List<Album>> = flowOf(emptyList())
        override val songs: Flow<List<TrackWithAlbum>> = flowOf(emptyList())
        override val recentAlbums: Flow<List<Album>> = flowOf(emptyList())

        override fun albumWithTracks(albumId: Long): Flow<AlbumWithTracks?> = flowOf(null)
        override suspend fun getAlbum(albumId: Long): Album? = null
        override suspend fun getAlbumBySourceKey(source: String, bvid: String, page: Int): Album? = null
        override suspend fun trackOrders(albumIds: Set<Long>): Map<Long, List<String>> = error("unexpected queue lookup")
        override suspend fun getTracks(albumId: Long): List<Track> = emptyList()
        override suspend fun getTrack(trackId: Long): Track? = null
        override suspend fun saveAlbumWithTracks(album: Album, tracks: List<Track>): Long = 0L
        override suspend fun updateAlbum(album: Album) = Unit
        override suspend fun updateAlbumInfo(albumId: Long, title: String, artist: String): Boolean = true
        override suspend fun replaceTracks(albumId: Long, tracks: List<Track>) = Unit
        override suspend fun deleteAlbum(albumId: Long) = Unit
        override suspend fun updateAlbumCover(albumId: Long, coverLocalPath: String?): Boolean {
            updateError?.let { throw it }
            coverUpdates += albumId to coverLocalPath
            return true
        }
        override suspend fun markPlayed(albumId: Long, trackId: Long) = Unit
        override fun searchSongs(query: String): Flow<List<TrackWithAlbum>> = flowOf(emptyList())
        override fun searchAlbums(query: String): Flow<List<Album>> = flowOf(emptyList())
        override suspend fun importAlbum(request: AlbumImportRequest): ImportResult = error("unused")
    }
}
