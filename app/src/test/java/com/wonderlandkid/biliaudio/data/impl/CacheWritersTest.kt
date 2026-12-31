package com.wonderlandkid.biliaudio.data.impl

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class CacheWritersTest {
    @Test fun nextDownloadOverlapsButConversionAndCleanupWait() = runBlocking {
        val writers = CacheWriters()
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            writers.write("a", { true }) { convert ->
                convert()
                events += "convert a"
                release.await()
            }
        }
        writers.cleanIfIdle { fail("active conversion") }
        val next = launch(start = CoroutineStart.UNDISPATCHED) {
            writers.write("b", { true }) { convert ->
                events += "download b"
                convert()
                events += "convert b"
            }
        }
        val delete = launch(start = CoroutineStart.UNDISPATCHED) { writers.exclusive { events += "delete" } }
        assertEquals(listOf("convert a", "download b"), events)
        release.complete(Unit)
        withTimeout(2000) { joinAll(first, next, delete) }
        writers.cleanIfIdle { events += "clean" }
        assertEquals(listOf("convert a", "download b", "convert b", "delete", "clean"), events)
    }

    @Test fun cancellationReleasesBothStagesAndConflictingWritesWait() = runBlocking {
        val writers = CacheWriters()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            writers.write("a", { true }) { convert -> convert(); awaitCancellation() }
        }
        for (key in listOf("a", "low-space", null)) {
            val blocked = launch(start = CoroutineStart.UNDISPATCHED) {
                writers.write(key, { key != "low-space" }) { fail("must serialize $key") }
            }
            blocked.cancelAndJoin()
        }
        val next = launch(start = CoroutineStart.UNDISPATCHED) {
            writers.write("b", { true }) { convert -> convert(); fail("must wait for a") }
        }
        next.cancelAndJoin()
        first.cancelAndJoin()
        withTimeout(2000) { writers.exclusive { Unit } }
    }
}
