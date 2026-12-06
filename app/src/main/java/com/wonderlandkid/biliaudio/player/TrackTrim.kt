package com.wonderlandkid.biliaudio.player

import android.content.Context
import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track
import com.wonderlandkid.biliaudio.data.model.TrackWithAlbum
import kotlin.math.pow

internal object TrackTrim {
    const val MaxLevel = 3
    const val StepDb = 1.0

    fun preferences(context: Context) = context.getSharedPreferences("track_volume_trim", Context.MODE_PRIVATE)

    /** 单张专辑的键：有分曲用分曲 uid，未分割专辑（无曲目）回退到 album:<id>。 */
    fun albumKeys(albumId: Long, tracks: List<Track>): Set<String> = if (tracks.isEmpty()) {
        setOf("album:$albumId")
    } else {
        tracks.mapTo(mutableSetOf()) { track -> track.uid.ifBlank { "album:$albumId" } }
    }

    /**
     * 批量写专辑档位的键集：专辑现有曲目键 + 当前有效播放键。
     * 队列可能仍持有保存分割点前的旧 UID（如未分割专辑刚保存分割点），只写新键会让当前增益读不到新值。
     */
    fun keysForAlbumBatch(albumKeys: Set<String>, effectiveKey: String?): Set<String> =
        if (effectiveKey.isNullOrEmpty()) albumKeys else albumKeys + effectiveKey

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
        val db = (gainDb(level) - gainDb(0)).toInt()
        return when {
            db == 0 -> "0 dB（基准）"
            db > 0 -> "+$db dB"
            else -> "$db dB"
        }
    }
}
