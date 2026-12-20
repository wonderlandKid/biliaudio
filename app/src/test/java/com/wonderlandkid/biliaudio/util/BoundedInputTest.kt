package com.wonderlandkid.biliaudio.util

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BoundedInputTest {
    @Test
    fun exactLimitIsInclusiveAcrossBufferBoundaries() {
        val bytes = ByteArray(65537) { it.toByte() }
        assertArrayEquals(bytes, bytes.inputStream().readBounded(bytes.size, "过大"))
        val error = assertThrows(IOException::class.java) {
            bytes.inputStream().readBounded(bytes.size - 1, "过大")
        }
        assertEquals("过大", error.message)
    }
}
