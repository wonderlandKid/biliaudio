package com.wonderlandkid.biliaudio.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestTaskTest {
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
