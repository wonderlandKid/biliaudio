package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 仅在主线程替换任务。取消回调和 Main.immediate 都可能同步触发下一次替换。 */
internal class LatestTask(private val scope: CoroutineScope) {
    private var job: Job? = null
    val isActive get() = job?.isCompleted == false

    fun cancel() {
        val previous = job
        job = null
        previous?.cancel()
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) {
        val previous = job
        val next = scope.launch(start = CoroutineStart.LAZY, block = block)
        job = next
        previous?.cancel()
        next.start()
    }
}
