package com.wonderlandkid.biliaudio.ui

import com.wonderlandkid.biliaudio.data.repository.CacheDownloadProgress

/** 下载按字节、转换按音频时间计量，不能跨阶段或跨长停顿估速。 */
internal class CacheStageTimer {
    private var previous: CacheDownloadProgress? = null
    private var lastMs = 0L
    private var startMs = 0L
    private var baseline = 0L

    fun remainingSeconds(progress: CacheDownloadProgress, now: Long): Long? {
        val last = previous
        if (last == null || last.pageIndex != progress.pageIndex || last.converting != progress.converting ||
            progress.completed < last.completed || now - lastMs > 30_000
        ) {
            startMs = now
            baseline = progress.completed
        }
        previous = progress
        lastMs = now
        val elapsed = now - startMs
        val advanced = progress.completed - baseline
        val remaining = (progress.total ?: return null) - progress.completed
        if (elapsed < 1000 || advanced <= 0 || remaining <= 0) return null
        return (remaining.toDouble() / advanced * elapsed / 1000).toLong().coerceAtLeast(1)
    }
}

internal fun Long.cacheTimeLabel() = if (this < 60) "$this 秒" else "${(this + 59) / 60} 分钟"
