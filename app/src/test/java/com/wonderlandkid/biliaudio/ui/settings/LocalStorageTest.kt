package com.wonderlandkid.biliaudio.ui.settings

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.LOCAL_ALBUM_SOURCE
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalStorageTest {
    @Test fun countsOnlyImportedFilesOnceAndKeepsUnreadableAlbumsVisible() = runBlocking {
        val album = Album(1, LOCAL_ALBUM_SOURCE, "first", 0, title = "A", artist = "B", coverUrl = "", durationMs = 5000)
        val other = album.copy(id = 2, bvid = "other")
        val reads = mutableListOf<String>()
        val items = localStorage(
            listOf(album, other),
            mapOf(1L to listOf("a", "b", "c", "d", "missing"), 2L to listOf("e")),
            readIndex = { key ->
                if (key == "other") error("broken index")
                mapOf("a" to "file", "b" to "file", "c" to "denied", "d" to "unknown", "extra" to "unused")
            },
            sizeBytes = { url ->
                reads += url
                when (url) {
                    "file" -> 100L
                    "denied" -> throw SecurityException()
                    else -> null
                }
            },
        )
        assertEquals(listOf("file", "denied", "unknown"), reads)
        assertEquals(listOf(LocalItemUi(album, 5, 100, 3), LocalItemUi(other, 1, 0, 1)), items)
    }
}
