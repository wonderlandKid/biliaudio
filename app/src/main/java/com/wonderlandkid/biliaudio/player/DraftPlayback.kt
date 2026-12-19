package com.wonderlandkid.biliaudio.player

import com.wonderlandkid.biliaudio.data.model.Album
import com.wonderlandkid.biliaudio.data.model.Track

data class DraftPlayback(
    val owner: String,
    val album: Album,
    val tracks: List<Track>,
    val index: Int,
    val positionMs: Long,
    val loop: Boolean,
    val play: Boolean,
)
