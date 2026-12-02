package com.wonderlandkid.biliaudio.player

import android.content.Context
import android.media.AudioManager
import kotlin.math.pow

internal object TrackTrim {
    fun preferences(context: Context) = context.getSharedPreferences("track_volume_trim", Context.MODE_PRIVATE)

    // 设备音量曲线各异，按约 48 dB 的可听范围估算每格；为正向微调预留三档余量。
    fun gain(context: Context, level: Int): Float {
        val manager = context.getSystemService(AudioManager::class.java)
        val steps = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val quarterStepDb = 48.0 / steps / 4
        return 10.0.pow((level.coerceIn(-3, 3) - 3) * quarterStepDb / 20).toFloat()
    }
}
