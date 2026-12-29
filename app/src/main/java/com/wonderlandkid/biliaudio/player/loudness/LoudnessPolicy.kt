package com.wonderlandkid.biliaudio.player.loudness

internal data class GainSection(val songs: List<Song>, val mode: Mode)

/** 只看原始队列，不看洗牌顺序。每次完整出现独立计算，不能把同专辑的零散曲目拼起来。 */
internal fun Options.sections(
    songs: List<Song>,
    contextKey: String,
    albumOrder: Map<Long, List<String>>,
    overrideFor: (String) -> Mode?,
): List<GainSection> {
    val policy = when {
        !enabled -> Mode.OFF
        contextKey.startsWith("playlist:") -> overrideFor(contextKey) ?: playlist
        contextKey.startsWith("album:") || contextKey.startsWith("discography:") -> Mode.SMART
        else -> other
    }
    if (policy != Mode.SMART) return listOf(GainSection(songs, policy))

    val result = mutableListOf<GainSection>()
    var start = 0
    var i = 0
    while (i < songs.size) {
        val id = songs[i].album.id
        val order = albumOrder[id].orEmpty()
        val size = when {
            songs[i].track.uid == "album:$id" -> 1
            order.isNotEmpty() && i + order.size <= songs.size && order.indices.all {
                songs[i + it].track.uid == order[it]
            } -> order.size
            else -> {
                i++
                continue
            }
        }
        if (start < i) result += GainSection(songs.subList(start, i), singles)
        result += GainSection(songs.subList(i, i + size), overrideFor("album:$id") ?: album)
        i += size
        start = i
    }
    if (start < i) result += GainSection(songs.subList(start, i), singles)
    return result
}
