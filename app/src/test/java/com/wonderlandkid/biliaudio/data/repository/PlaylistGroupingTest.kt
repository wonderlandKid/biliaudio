package com.wonderlandkid.biliaudio.data.repository

import com.wonderlandkid.biliaudio.data.impl.ArchiveBundleCodec
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.completeGroupIds
import com.wonderlandkid.biliaudio.data.model.BackupPlaylist
import com.wonderlandkid.biliaudio.data.model.BackupPlaylistEntry
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import com.wonderlandkid.biliaudio.data.model.UserDataBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistGroupingTest {
    private fun song(uid: String, bvid: String = "BV1") = TrackWithAlbum(
        track = Track(uid = uid, albumId = 1L, index = 0, title = uid, startMs = 0L, endMs = 1_000L),
        album = Album(bvid = bvid, cid = 1L, title = "专辑", artist = "歌手", coverUrl = "", durationMs = 1_000L),
    )

    @Test
    fun `align keeps first occurrence order and matching group id`() {
        val songs = listOf(song("a"), song("b"), song("a"), song(""), song("c"), song("d"))
        val groups = listOf("g1", "g1", "g2", "g3", null, "  ")
        val aligned = alignGroupedSongs(songs, groups)
        assertEquals(listOf("a", "b", "c", "d"), aligned.map { it.song.track.uid })
        assertEquals(listOf("g1", "g1", null, null), aligned.map { it.groupId })
    }

    @Test
    fun `align treats missing group ids as ungrouped`() {
        val aligned = alignGroupedSongs(listOf(song("a"), song("b")), emptyList())
        assertEquals(listOf<String?>(null, null), aligned.map { it.groupId })
    }

    @Test
    fun `only complete explicit groups survive deduplication and legacy edits`() {
        val album = listOf(song("a"), song("b"))
        val group = listOf("g", "g")
        val singles = listOf(null, null)
        assertEquals(group, completeGroupIds(album, group, album))
        assertEquals(singles, completeGroupIds(album, singles, album))
        assertEquals(singles, completeGroupIds(album.reversed(), group, album))
        assertEquals(listOf(null), completeGroupIds(album.take(1), group.take(1), album))
    }

    @Test
    fun `old backup without group id stays readable`() {
        val old = """{"format":"biliaudio-user-data","version":1,"exportedAt":0,"playlists":[{"name":"通勤","entries":[{"bvid":"BV1","startMs":0}]}],"stats":[]}"""
        val backup = ArchiveBundleCodec.prettyJson.decodeFromString(UserDataBackup.serializer(), old)
        assertNull(backup.playlists.single().entries.single().groupId)
    }

    @Test
    fun `grouped backup entries round trip order and group ids`() {
        val doc = UserDataBackup(
            playlists = listOf(
                BackupPlaylist(
                    name = "通勤",
                    entries = listOf(
                        BackupPlaylistEntry(bvid = "BV1", startMs = 0L, groupId = "g1"),
                        BackupPlaylistEntry(bvid = "BV1", startMs = 60_000L, groupId = "g1"),
                        BackupPlaylistEntry(bvid = "BV1", startMs = 120_000L, groupId = null),
                    ),
                ),
            ),
        )
        val encoded = ArchiveBundleCodec.prettyJson.encodeToString(UserDataBackup.serializer(), doc)
        val decoded = ArchiveBundleCodec.prettyJson.decodeFromString(UserDataBackup.serializer(), encoded)
        assertEquals(doc, decoded)
        assertEquals(listOf("g1", "g1", null), decoded.playlists.single().entries.map { it.groupId })
    }
}
