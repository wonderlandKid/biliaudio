package com.wonderlandkid.biliaudio.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVisibilityTest {

    @Test
    fun backgroundRequiresLastActivityToStopWithoutRecreation() {
        assertTrue(shouldReportBackground(remainingStarted = 0, changingConfigurations = false))
        assertTrue(shouldReportBackground(remainingStarted = -1, changingConfigurations = false))
        assertFalse(shouldReportBackground(remainingStarted = 0, changingConfigurations = true))
        assertFalse(shouldReportBackground(remainingStarted = 1, changingConfigurations = false))
    }
}
