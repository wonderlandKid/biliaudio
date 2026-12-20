package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** 在播放器主线程调用。等 Media3 分发完错误和 IDLE 后再执行，解码降级优先于普通重试。 */
internal class PlaybackRecovery(private val scope: CoroutineScope) {
    private var pending: Job? = null
    var flacPending = false
        private set

    fun schedule(flac: Boolean, recover: () -> Unit) {
        if (flacPending) return
        cancel()
        flacPending = flac
        pending = scope.launch {
            yield()
            // prepare 会同步触发新回调，先释放当前任务，避免清掉回调刚安排的重试。
            pending = null
            flacPending = false
            recover()
        }
    }

    fun cancel() {
        pending?.cancel()
        pending = null
        flacPending = false
    }
}
