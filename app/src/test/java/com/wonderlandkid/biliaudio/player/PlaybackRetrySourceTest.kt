package com.wonderlandkid.biliaudio.player

import androidx.media3.common.PlaybackException
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource.LOCAL
import com.wonderlandkid.biliaudio.player.PlaybackAudioSource.ONLINE
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRetrySourceTest {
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
