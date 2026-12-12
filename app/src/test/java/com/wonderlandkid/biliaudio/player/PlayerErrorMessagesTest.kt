package com.wonderlandkid.biliaudio.player

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerErrorMessagesTest {

    @Test
    fun playbackErrorMessages_mapCommonErrorCodes() {
        assertEquals(
            PlayerErrorMessages.NETWORK,
            PlayerErrorMessages.forPlaybackErrorCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
        )
        assertEquals(
            PlayerErrorMessages.NETWORK,
            PlayerErrorMessages.forPlaybackErrorCode(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT),
        )
        assertTrue(
            PlayerErrorMessages.forPlaybackErrorCode(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
                .contains("音频流获取失败"),
        )
        assertEquals(
            PlayerErrorMessages.STREAM_PARSE,
            PlayerErrorMessages.forPlaybackErrorCode(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED),
        )
        assertTrue(PlayerErrorMessages.forPlaybackErrorCode(Int.MAX_VALUE).isNotBlank())
    }

    @Test
    fun localPlaybackErrors_distinguishAuthorizationFromMissingReferencesAndFiles() {
        val code = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        val permissionError = PlaybackException(null, java.io.IOException(SecurityException()), code)
        val indexError = PlaybackException(null, java.io.IOException(LocalAudioReferenceException()), code)
        val fileError = PlaybackException(null, java.io.FileNotFoundException(), code)

        assertTrue(PlayerErrorMessages.forLocalPlaybackError(permissionError).contains("权限已失效"))
        assertTrue(PlayerErrorMessages.forLocalPlaybackError(indexError).contains("音频引用"))
        assertEquals("找不到原音频文件，请确认文件仍在原文件夹", PlayerErrorMessages.forLocalPlaybackError(fileError))
    }

    @Test
    fun localPlaybackErrors_explainUnsupportedAudio() {
        val error = PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        assertTrue(PlayerErrorMessages.forLocalPlaybackError(error).contains("无法解码本地音频"))
    }

    @Test
    fun playbackErrorMessages_preferReadableExceptionMessage() {
        assertEquals(
            "该专辑还没有分曲，请先编辑分曲时间点",
            PlayerErrorMessages.forException(IllegalStateException("该专辑还没有分曲，请先编辑分曲时间点")),
        )
        assertEquals(
            PlayerErrorMessages.AUDIO_STREAM_UNAVAILABLE,
            PlayerErrorMessages.forException(RuntimeException("boom")),
        )
    }
}
