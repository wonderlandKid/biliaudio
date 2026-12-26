package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive

/** 主线程串行提交。只有 load 可以挂起，提交时读取最新意图，旧请求不能执行后续 seek。 */
internal class QueueCoordinator(
    scope: CoroutineScope,
    private val onLoading: (PendingSwitch) -> Unit,
    private val onFailure: (Exception) -> Unit,
) {
    private val task = LatestTask(scope)
    var pending: PendingSwitch? = null
        private set

    fun cancel() {
        pending = null
        task.cancel()
    }

    fun restore(block: suspend CoroutineScope.() -> Unit) = task.launch(block)

    fun submit(
        key: String?,
        play: Boolean,
        load: suspend () -> PlaybackQueue?,
        after: (() -> Unit)? = null,
        commit: (PlaybackQueue?, Boolean) -> Unit,
    ) {
        val request = PendingSwitch(key, play)
        pending = request
        task.launch {
            try {
                onLoading(request)
                val queue = load()
                ensureActive()
                commit(queue, request.play)
                if (pending === request) {
                    pending = null
                    after?.invoke()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                onFailure(e)
            } finally {
                if (pending === request) pending = null
            }
        }
    }
}
