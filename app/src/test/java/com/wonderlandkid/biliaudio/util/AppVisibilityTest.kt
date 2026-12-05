package com.wonderlandkid.biliaudio.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVisibilityTest {

    @Test
    fun lastActivityStopsNormally_reportsBackground() {
        assertTrue(shouldReportBackground(remainingStarted = 0, changingConfigurations = false))
    }

    @Test
    fun lastActivityStopsForRecreation_keepsForeground() {
        assertFalse(shouldReportBackground(remainingStarted = 0, changingConfigurations = true))
    }

    @Test
    fun anotherActivityStillStarted_staysForeground() {
        assertFalse(shouldReportBackground(remainingStarted = 1, changingConfigurations = false))
    }

    @Test
    fun negativeCounterIsClampedToBackground() {
        assertTrue(shouldReportBackground(remainingStarted = -1, changingConfigurations = false))
    }
}
