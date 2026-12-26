package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestTaskTest {
    @Test
    fun onlyLatestQueueCanCommitAndRunFollowUp() {
        val coordinator = QueueCoordinator(CoroutineScope(Dispatchers.Unconfined), {}, { throw it })
        val events = mutableListOf<String>()
        val result = CompletableDeferred<PlaybackQueue>()
        coordinator.submit("a", true, { result.await() }, { events += "stale seek" }) { _, _ -> events += "a" }
        coordinator.submit("b", true, { result.await() }, { events += "seek" }) { _, play -> events += "b:$play" }
        coordinator.pending!!.play = false
        result.complete(PlaybackQueue.Empty)
        assertEquals(listOf("b:false", "seek"), events)
        assertEquals(null, coordinator.pending)
    }

    @Test
    fun replacementFromCancellationWinsEvenBeforeNextTaskStarts() {
        val task = LatestTask(CoroutineScope(Dispatchers.Unconfined))
        val events = mutableListOf<String>()
        task.launch {
            try {
                awaitCancellation()
            } finally {
                task.launch { events += "latest" }
            }
        }
        task.launch { events += "superseded" }
        assertEquals(listOf("latest"), events)
    }
}
