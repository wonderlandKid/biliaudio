package com.wonderlandkid.biliaudio.player

import android.content.Context
import androidx.media3.common.PlaybackException

internal object PlaybackSourcePreference {
    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("playback_source", Context.MODE_PRIVATE)

    fun isOnlineFirst(context: Context): Boolean =
        preferences(context).getBoolean("online_first", false)

    fun setOnlineFirst(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("online_first", enabled).apply()
    }
}

internal fun playbackRetrySource(
    errorCode: Int,
    failedSource: PlaybackAudioSource?,
    hasLocalCache: Boolean,
): PlaybackAudioSource = when {
    // 播放器内部检查失败时先重建当前来源，避免把运行时异常误当成缓存失效。
    errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK && failedSource != null -> failedSource
    failedSource != PlaybackAudioSource.LOCAL && hasLocalCache -> PlaybackAudioSource.LOCAL
    else -> PlaybackAudioSource.ONLINE
}
