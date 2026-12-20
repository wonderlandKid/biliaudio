package com.wonderlandkid.biliaudio.player

import androidx.media3.common.PlaybackException
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource.LOCAL
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource.ONLINE
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceUntilIdle

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PlaybackRetrySourceTest {
    @Test
    fun switchingAwayAndBackCancelsOldRetryEvenForIdenticalMediaIds() = runTest {
        val recovery = PlaybackRecovery(this)
        val events = mutableListOf<String>()
        recovery.schedule(flac = false) { events += "old A" }
        recovery.cancel()
        recovery.schedule(flac = true) { events += "B" }
        recovery.cancel()
        recovery.schedule(flac = false) { events += "new A" }
        advanceUntilIdle()
        assertEquals(listOf("new A"), events)
    }

    @Test
    fun codecFallbackWinsAndReentrantCallbacksKeepTheirOwnJob() = runTest {
        val recovery = PlaybackRecovery(this)
        val events = mutableListOf<String>()
        recovery.schedule(flac = false) { events += "obsolete" }
        recovery.schedule(flac = true) {
            events += "codec"
            recovery.schedule(flac = false) { events += "new item" }
        }
        recovery.schedule(flac = false) { events += "duplicate" }
        advanceUntilIdle()
        assertEquals(listOf("codec", "new item"), events)
    }

    @Test
    fun runtimeErrorKeepsTheOpenedSource() {
        val error = PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
        assertEquals(LOCAL, playbackRetrySource(error, LOCAL, hasLocalCache = true))
        assertEquals(ONLINE, playbackRetrySource(error, ONLINE, hasLocalCache = true))
    }

    @Test
    fun sourceErrorsStillFallBackToTheOtherAvailableSource() {
        assertEquals(ONLINE, playbackRetrySource(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, LOCAL, false))
        val error = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        assertEquals(LOCAL, playbackRetrySource(error, ONLINE, hasLocalCache = true))
        assertEquals(ONLINE, playbackRetrySource(error, ONLINE, hasLocalCache = false))
    }

    @Test
    fun runtimeErrorBeforeOpeningASourceUsesCacheIfAvailable() {
        val error = PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
        assertEquals(LOCAL, playbackRetrySource(error, null, hasLocalCache = true))
        assertEquals(ONLINE, playbackRetrySource(error, null, hasLocalCache = false))
    }
}
