package com.wonderlandkid.biliaudio.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer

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

/** Media3 在样本超过解码器输入缓冲时抛出的异常（公开类型，可在错误回调中识别）。 */
@OptIn(UnstableApi::class)
internal fun isFlacInputBufferTooSmall(error: Throwable): Boolean =
    generateSequence(error) { current -> current.cause }
        .any { it is DecoderInputBuffer.InsufficientCapacityException }

/**
 * FLAC 输入缓冲不足是否应触发当前媒体项的一次普通音质恢复。
 *
 * 只处理在线/缓存的 FLAC 音轨；本地导入专辑、AAC、网络错误以及已经恢复过的媒体项返回 false，
 * 保持原有播放路径。
 */
internal fun shouldRecoverFromFlacCodecError(
    error: Throwable,
    currentInputIsFlac: Boolean,
    isLocalAlbum: Boolean,
    alreadyRecovered: Boolean,
): Boolean = !alreadyRecovered &&
    currentInputIsFlac &&
    !isLocalAlbum &&
    isFlacInputBufferTooSmall(error)

/**
 * 音频 codec 错误是否属于当前播放的媒体期/窗口。
 *
 * Media3 的 analytics 回调可能在切歌后异步到达；旧媒体期的错误不能触发新曲目的恢复。
 * 参数直接取 `AnalyticsListener.EventTime` 的对应字段，便于单测乱序与切歌场景。
 */
internal fun isCurrentAudioCodecEvent(
    eventWindowIndex: Int,
    currentWindowIndex: Int,
    eventMediaPeriod: Any?,
    currentMediaPeriod: Any?,
): Boolean = eventWindowIndex == currentWindowIndex &&
    eventMediaPeriod != null &&
    eventMediaPeriod == currentMediaPeriod

/** FLAC 输入缓冲恢复已经是明确尝试：该媒体项再失败时直接展示错误，不再走通用源切换。 */
internal fun flacRecoveryShouldStopRetry(recoveredMediaId: String?, currentMediaId: String?): Boolean =
    recoveredMediaId != null && recoveredMediaId == currentMediaId

/** 同一曲内的真实 Seek（含系统媒体会话）应取消待执行的 FLAC 恢复；过渡/循环调整不取消。 */
internal fun shouldCancelFlacRecoveryOnPositionDiscontinuity(reason: Int): Boolean =
    reason == Player.DISCONTINUITY_REASON_SEEK
