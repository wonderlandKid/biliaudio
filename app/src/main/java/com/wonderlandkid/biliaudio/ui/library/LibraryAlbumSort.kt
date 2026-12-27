package com.wonderlandkid.biliaudio.ui.library

import com.materialkolor.hct.Hct
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.ui.theme.NEUTRAL_COVER_SEED
import java.text.Collator
import java.util.Locale
import kotlin.random.Random

internal fun sortAlbums(
    albums: List<Album>,
    sort: LibraryAlbumSort,
    colors: Map<Long, Int> = emptyMap(),
    randomSeed: Long = 0L,
): List<Album> {
    val names = Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
    val title = compareBy<Album, String>(names) { it.title }.thenBy { it.id }
    val order = when (sort) {
        LibraryAlbumSort.TITLE -> title
        LibraryAlbumSort.ARTIST -> compareBy<Album, String>(names) { it.artist.normalizedArtistName() }
        LibraryAlbumSort.RECENT_PLAYED -> compareByDescending { it.lastPlayedAt }
        LibraryAlbumSort.RECENT_ADDED -> compareByDescending { it.createdAt }
        LibraryAlbumSort.SHUFFLE -> return albums.sortedBy { it.id }.shuffled(Random(randomSeed))
        LibraryAlbumSort.COLOR -> {
            val keys = colors.mapValues { (_, seed) -> Hct.fromInt(seed) }
            compareBy<Album> { colors[it.id] == null }
                .thenBy { colors[it.id] == NEUTRAL_COVER_SEED }
                .thenBy { keys[it.id]?.hue }
                .thenByDescending { keys[it.id]?.chroma }
                .thenBy { keys[it.id]?.tone }
        }
    }
    return albums.sortedWith(order.then(title))
}
