package com.wonderlandkid.biliaudio.player

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 播放音量淡入淡出与暂停意图的唯一所有者。
 *
 * 共用引擎注入的 [scope]，不创建独立作用域；步进间隔、缓动曲线和完成回调顺序与原实现一致。
 */
internal class PlaybackVolumeFader(
    private val scope: CoroutineScope,
    private val applyVolume: (Float) -> Unit,
    private val elapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() },
) {

    companion object {
        const val PLAY_FADE_MS = 240L
        const val PAUSE_FADE_MS = 180L
        private const val FADE_STEP_MS = 16L
    }

    var gain: Float = 0f
        private set

    /** 淡出期间 playWhenReady 仍为 true，用该标记兑现用户暂停请求。 */
    var pauseRequested: Boolean = false
        private set

    private var fadeJob: Job? = null

    fun syncVolume() {
        applyVolume(gain)
    }

    fun markPauseRequested() {
        pauseRequested = true
    }

    fun clearPauseRequested() {
        pauseRequested = false
    }

    fun fadeTo(target: Float, durationMs: Long, onComplete: () -> Unit = {}) {
        fadeJob?.cancel()
        val initial = gain
        fadeJob = scope.launch {
            val start = elapsedRealtime()
            while (gain != target) {
                val fraction = ((elapsedRealtime() - start).toFloat() / durationMs).coerceIn(0f, 1f)
                val eased = fraction * fraction * (3f - 2f * fraction)
                gain = if (fraction == 1f) target else initial + (target - initial) * eased
                applyVolume(gain)
                if (fraction < 1f) delay(FADE_STEP_MS)
            }
            onComplete()
        }
    }

    fun reset() {
        fadeJob?.cancel()
        pauseRequested = false
        gain = 0f
        applyVolume(gain)
    }
}
