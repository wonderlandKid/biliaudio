package com.wonderlandkid.biliaudio.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeUtilsTest {

    @Test
    fun `formatDuration handles minutes and hours`() {
        assertEquals("00:00", TimeUtils.formatDuration(0))
        assertEquals("00:05", TimeUtils.formatDuration(5_000))
        assertEquals("01:23", TimeUtils.formatDuration(83_000))
        assertEquals("59:59", TimeUtils.formatDuration(3_599_000))
        assertEquals("1:00:00", TimeUtils.formatDuration(3_600_000))
        assertEquals("1:02:03", TimeUtils.formatDuration(3_723_000))
        assertEquals("2:03:04", TimeUtils.formatDuration(7_384_000))
    }

    @Test
    fun `formatDuration rounds to nearest second`() {
        assertEquals("00:02", TimeUtils.formatDuration(1_600))
        assertEquals("00:01", TimeUtils.formatDuration(1_400))
    }

    @Test
    fun `formatDurationPrecise keeps millis`() {
        assertEquals("01:23.400", TimeUtils.formatDurationPrecise(83_400))
        assertEquals("03:21.500", TimeUtils.formatDurationPrecise(201_500))
        assertEquals("00:00.001", TimeUtils.formatDurationPrecise(1))
    }

    @Test
    fun `formatHumanDuration is readable`() {
        assertEquals("不到 1 分钟", TimeUtils.formatHumanDuration(30_000))
        assertEquals("1 分钟", TimeUtils.formatHumanDuration(60_000))
        assertEquals("1 小时", TimeUtils.formatHumanDuration(3_600_000))
        assertEquals("1 小时 23 分钟", TimeUtils.formatHumanDuration(4_980_000))
    }

    @Test
    fun `解析秒数、分秒和时分秒，兼容长视频与小数秒`() {
        val cases = listOf(
            "0" to 0L,
            "83" to 83_000L,
            "1:23" to 83_000L,
            "  1:23  " to 83_000L,
            "01:23.500" to 83_500L,
            "1:23,500" to 83_500L,
            "655:53" to 39_353_000L,
            "1:02:03" to 3_723_000L,
            "01:02:03.5" to 3_723_500L,
            "01:22:23" to 4_943_000L,
        )
        for ((input, expected) in cases) {
            assertEquals("解析 '$input'", expected, TimeUtils.parseTimeToMs(input))
        }
    }

    @Test
    fun `拒绝空值、非法字段和负时间`() {
        for (input in listOf("", "abc", "1:2:3:4", "1:xx", "1:-2", "-3")) {
            assertNull("应拒绝 '$input'", TimeUtils.parseTimeToMs(input))
        }
    }

    @Test
    fun `拒绝溢出与非有限数字`() {
        for (input in listOf(
            "99999999999999999999",
            "9223372036854775807",
            "9223372036854775807:00",
            "1:NaN",
            "1:Infinity",
            "1:1e300",
            "1:99999999999999999999",
        )) {
            assertNull("应拒绝 '$input'", TimeUtils.parseTimeToMs(input))
        }
    }

    @Test
    fun `parseBiliDurationText works`() {
        assertEquals(235_000L, TimeUtils.parseBiliDurationText("3:55"))
        assertEquals(0L, TimeUtils.parseBiliDurationText(""))
    }
}
