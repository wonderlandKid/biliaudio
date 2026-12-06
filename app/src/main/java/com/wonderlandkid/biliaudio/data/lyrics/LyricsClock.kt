package com.wonderlandkid.biliaudio.data.lyrics

import android.os.SystemClock
import kotlin.math.abs

/**
 * 歌词显示时钟：把 250ms 一次的播放进度在两次 tick 之间按真实经过时间外推。
 *
 * 只有 `isPlaying` 时才外推；暂停/缓冲时精确使用状态里的位置。定位仍走
 * [LyricsTimeline.effectiveTimeMs]，保证播放页与桌面歌词用同一套「位置 + 偏移」规则。
 *
 * 播放状态 tick 与 Compose 锚定之间有几帧延迟，外推值可能短暂领先于下一次采样；
 * 新采样若只是连续播放中的微小回拨，就在同一段播放轨迹内保持已显示时间不倒退；
 * 真正的位置跳跃（seek、循环回起点）或播放/偏移切换则立即重锚，允许时间回退。
 */
class LyricsClock(private val nowMs: () -> Long = { SystemClock.elapsedRealtime() }) {

    private var anchorPositionMs = 0L
    private var anchorAtMs = 0L
    private var hasAnchor = false

    private var lastPositionMs: Long? = null
    private var lastPlaying = false
    private var lastDelayMs = 0L
    private var lastDiscontinuitySeq = 0L

    /** 当前播放轨迹内已显示到的最晚时间；离散事件时清空。 */
    private var displayFloorMs: Long? = null

    fun effectiveTimeMs(
        positionMs: Long,
        isPlaying: Boolean,
        delayMs: Long,
        durationMs: Long,
        positionDiscontinuitySeq: Long = 0L,
    ): Long {
        val now = nowMs()
        val discontinuityChanged = positionDiscontinuitySeq != lastDiscontinuitySeq
        val changed = lastPositionMs != positionMs ||
            lastPlaying != isPlaying ||
            lastDelayMs != delayMs ||
            discontinuityChanged ||
            !hasAnchor
        if (changed) {
            val elapsed = if (hasAnchor) (now - anchorAtMs).coerceAtLeast(0L) else 0L
            val expected = if (hasAnchor && lastPlaying) anchorPositionMs + elapsed else positionMs
            val backwardMs = expected - positionMs
            val isSeek = abs(backwardMs) > CONTINUOUS_BACKTRACK_TOLERANCE_MS
            val isDiscrete = !isPlaying || !lastPlaying || delayMs != lastDelayMs ||
                !hasAnchor || isSeek || discontinuityChanged
            if (isDiscrete) displayFloorMs = null
            anchorPositionMs = positionMs
            anchorAtMs = now
            hasAnchor = true
            lastPositionMs = positionMs
            lastPlaying = isPlaying
            lastDelayMs = delayMs
            lastDiscontinuitySeq = positionDiscontinuitySeq
        }

        val basePositionMs = if (isPlaying && hasAnchor) {
            anchorPositionMs + (now - anchorAtMs).coerceAtLeast(0L)
        } else {
            positionMs
        }
        val effective = LyricsTimeline.effectiveTimeMs(basePositionMs, delayMs, durationMs)
        if (!isPlaying) {
            displayFloorMs = null
            return effective
        }
        val floor = displayFloorMs
        return if (floor != null && effective < floor) {
            floor
        } else {
            displayFloorMs = effective
            effective
        }
    }

    private companion object {
        /**
         * 连续播放中允许被抑制的最大回拨。两次 250ms tick 之间只有几帧锚定延迟，
         * 实测回拨在 120ms 内；超过这个量级按真实 seek/循环处理，立即重锚。
         */
        const val CONTINUOUS_BACKTRACK_TOLERANCE_MS = 300L
    }
}
