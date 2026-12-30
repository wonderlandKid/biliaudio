package com.wonderlandkid.biliaudio.data.impl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LocalTrackIndexTest {
    @Test fun restoreRequiresExactCurrentOrLegacyIdentities() {
        val files = mapOf("B" to "2", "A" to "1")
        val legacy = mapOf("old:A" to "1", "old:B" to "2")
        assertEquals(files, matchLocalTracks(listOf("A", "B"), files) { error("unexpected fallback") })
        assertEquals(legacy, matchLocalTracks(legacy.keys.toList(), files) { legacy })
        for (uids in listOf(listOf("A", "C"), listOf("C", "D"))) {
            assertThrows(IllegalArgumentException::class.java) { matchLocalTracks(uids, files) { legacy } }
        }
    }
}
