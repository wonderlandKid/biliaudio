package com.wonderlandkid.biliaudio.player

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlin.math.pow

internal object TrackTrim {
    const val MaxLevel = 3
    const val StepDb = 1.5

    fun preferences(context: Context) = context.getSharedPreferences("track_volume_trim", Context.MODE_PRIVATE)

    fun libraryKeys(albums: List<Album>, songs: List<TrackWithAlbum>): Set<String> = buildSet {
        val songsByAlbum = songs.groupBy { it.album.id }
        for (album in albums) {
            val albumSongs = songsByAlbum[album.id].orEmpty()
            if (albumSongs.isEmpty()) {
                add("album:${album.id}")
            } else {
                albumSongs.forEach { song -> add(song.track.uid.ifBlank { "album:${album.id}" }) }
            }
        }
    }

    // ExoPlayer 的音量上限是 1，为正向微调保留三档余量。
    fun gainDb(level: Int): Double = (level.coerceIn(-MaxLevel, MaxLevel) - MaxLevel) * StepDb

    fun gain(level: Int): Float = 10.0.pow(gainDb(level) / 20).toFloat()

    fun gainLabel(level: Int): String {
        val relativeDb = gainDb(level) - gainDb(0)
        return when {
            relativeDb == 0.0 -> "0 dB（基准）"
            relativeDb > 0 -> "+$relativeDb dB"
            else -> "$relativeDb dB"
        }
    }
}
