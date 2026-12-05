package com.wonderlandkid.biliaudio.data.lyrics

import android.os.SystemClock

/**
 * 歌词显示时钟：把 250ms 一次的播放进度在两次 tick 之间按真实经过时间外推。
 *
 * 只有 `isPlaying` 时才外推；暂停/缓冲时精确使用状态里的位置。定位仍走
 * [LyricsTimeline.effectiveTimeMs]，保证播放页与桌面歌词用同一套「位置 + 偏移」规则。
 */
class LyricsClock(private val nowMs: () -> Long = { SystemClock.elapsedRealtime() }) {

    private var anchorPositionMs = 0L
    private var anchorAtMs = 0L
    private var hasAnchor = false

    /** 每次收到新的播放位置或播放状态变化时调用。 */
    fun anchor(positionMs: Long) {
        anchorPositionMs = positionMs
        anchorAtMs = nowMs()
        hasAnchor = true
    }

    fun effectiveTimeMs(
        positionMs: Long,
        isPlaying: Boolean,
        delayMs: Long,
        durationMs: Long,
    ): Long {
        val basePositionMs = if (isPlaying && hasAnchor) {
            val elapsed = nowMs() - anchorAtMs
            if (elapsed >= 0L) anchorPositionMs + elapsed else positionMs
        } else {
            positionMs
        }
        return LyricsTimeline.effectiveTimeMs(basePositionMs, delayMs, durationMs)
    }
}
