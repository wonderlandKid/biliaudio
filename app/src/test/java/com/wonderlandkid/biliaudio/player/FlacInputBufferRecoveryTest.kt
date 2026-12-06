package com.wonderlandkid.biliaudio.player

import androidx.media3.decoder.DecoderInputBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CP2 返工：FLAC 输入缓冲放大与「不触发播放错误」的缓冲不足恢复判定。 */
class FlacInputBufferRecoveryTest {

    private val bufferTooSmall =
        DecoderInputBuffer.InsufficientCapacityException(32768, 32781)

    @Test
    fun `FLAC 输入缓冲目标只放大不缩小`() {
        assertEquals(FLAC_MIN_INPUT_BUFFER_BYTES, flacInputBufferSize(0))
        assertEquals(FLAC_MIN_INPUT_BUFFER_BYTES, flacInputBufferSize(32768))
        assertEquals(FLAC_MIN_INPUT_BUFFER_BYTES, flacInputBufferSize(FLAC_MIN_INPUT_BUFFER_BYTES - 1))
        assertEquals(FLAC_MIN_INPUT_BUFFER_BYTES, flacInputBufferSize(FLAC_MIN_INPUT_BUFFER_BYTES))
        assertEquals(3 * FLAC_MIN_INPUT_BUFFER_BYTES, flacInputBufferSize(3 * FLAC_MIN_INPUT_BUFFER_BYTES))
    }

    @Test
    fun `识别包装后的 FLAC 输入缓冲不足`() {
        assertTrue(isFlacInputBufferTooSmall(bufferTooSmall))
        assertTrue(isFlacInputBufferTooSmall(RuntimeException("wrapped", bufferTooSmall)))
        assertFalse(isFlacInputBufferTooSmall(IllegalStateException("Buffer too small")))
    }

    @Test
    fun `FLAC 缓冲不足只在当前媒体项恢复一次`() {
        assertTrue(
            shouldRecoverFromFlacCodecError(
                error = bufferTooSmall,
                currentInputIsFlac = true,
                isLocalAlbum = false,
                alreadyRecovered = false,
            ),
        )
        assertFalse(
            shouldRecoverFromFlacCodecError(
                error = bufferTooSmall,
                currentInputIsFlac = true,
                isLocalAlbum = false,
                alreadyRecovered = true,
            ),
        )
    }

    @Test
    fun `AAC 本地专辑与普通错误保持原有路径`() {
        assertFalse(
            shouldRecoverFromFlacCodecError(
                error = bufferTooSmall,
                currentInputIsFlac = false,
                isLocalAlbum = false,
                alreadyRecovered = false,
            ),
        )
        assertFalse(
            shouldRecoverFromFlacCodecError(
                error = bufferTooSmall,
                currentInputIsFlac = true,
                isLocalAlbum = true,
                alreadyRecovered = false,
            ),
        )
        assertFalse(
            shouldRecoverFromFlacCodecError(
                error = IllegalStateException("network"),
                currentInputIsFlac = true,
                isLocalAlbum = false,
                alreadyRecovered = false,
            ),
        )
    }
}
