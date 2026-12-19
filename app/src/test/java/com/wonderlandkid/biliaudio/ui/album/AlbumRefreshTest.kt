package com.wonderlandkid.biliaudio.ui.album

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.BiliPage
import com.wonderlandkid.biliaudio.data.model.BiliVideoInfo
import com.wonderlandkid.biliaudio.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AlbumRefreshTest {
    private fun page(n: Int, cid: Long, durationMs: Long) =
        BiliPage(page = n, cid = cid, title = "P$n", durationMs = durationMs)

    private fun album(page: Int, cid: Long, durationMs: Long) = Album(
        bvid = "BV1",
        cid = cid,
        page = page,
        pageCount = 2,
        title = "标题",
        artist = "歌手",
        coverUrl = "old-cover",
        durationMs = durationMs,
    )

    private fun info(pages: List<BiliPage>) = BiliVideoInfo(
        bvid = "BV1",
        aid = 1L,
        title = "视频",
        coverUrl = "new-cover",
        durationMs = pages.sumOf { it.durationMs },
        ownerName = "UP",
        pages = pages,
    )

    @Test
    fun `single page keeps page and cid and uses matched page duration`() {
        val refreshed = refreshedAlbum(
            current = album(page = 2, cid = 22L, durationMs = 120L),
            info = info(listOf(page(1, 11L, 100L), page(2, 22L, 120L))),
            tracks = emptyList(),
        )
        assertEquals(2, refreshed.page)
        assertEquals(22L, refreshed.cid)
        assertEquals(120L, refreshed.durationMs)
        assertEquals(2, refreshed.pageCount)
        assertEquals("new-cover", refreshed.coverUrl)
    }

    @Test
    fun `multi page album keeps cumulative duration`() {
        val tracks = listOf(
            Track(uid = "u", albumId = 1L, index = 0, title = "P1", startMs = 0L, endMs = 100L, sourceCid = 11L),
        )
        val refreshed = refreshedAlbum(
            current = album(page = 1, cid = 11L, durationMs = 220L),
            info = info(listOf(page(1, 11L, 100L), page(2, 22L, 200L))),
            tracks = tracks,
        )
        assertEquals(1, refreshed.page)
        assertEquals(11L, refreshed.cid)
        assertEquals(220L, refreshed.durationMs)
    }

    @Test
    fun `rejects missing page, changed cid and tracks exceeding new duration`() {
        val current = album(page = 2, cid = 22L, durationMs = 120L)
        assertThrows(IllegalStateException::class.java) {
            refreshedAlbum(current, info(listOf(page(1, 11L, 100L))), emptyList())
        }
        assertThrows(IllegalStateException::class.java) {
            refreshedAlbum(current, info(listOf(page(2, 99L, 120L))), emptyList())
        }
        val longTrack = Track(
            uid = "u",
            albumId = 1L,
            index = 0,
            title = "long",
            startMs = 0L,
            endMs = 121L,
        )
        assertThrows(IllegalStateException::class.java) {
            refreshedAlbum(current, info(listOf(page(2, 22L, 120L))), listOf(longTrack))
        }
    }
}
