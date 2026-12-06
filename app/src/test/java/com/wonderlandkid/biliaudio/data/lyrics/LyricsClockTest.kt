package com.wonderlandkid.biliaudio.data.lyrics

import com.wonderlandkid.biliaudio.data.model.LyricItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsClockTest {

    private var now = 1_000L

    private fun clock() = LyricsClock(nowMs = { now })

    private fun LyricsClock.time(
        positionMs: Long,
        isPlaying: Boolean = true,
        delayMs: Long = 0L,
        durationMs: Long = 10_000L,
        seq: Long = 0L,
    ): Long = effectiveTimeMs(positionMs, isPlaying, delayMs, durationMs, seq)

    @Test
    fun playing_extrapolatesBetweenTicks() {
        val clock = clock()
        assertEquals(500L, clock.time(500))
        now = 1_400

        assertEquals(900L, clock.time(500))
    }

    @Test
    fun playing_appliesOffsetAfterExtrapolation() {
        val clock = clock()
        assertEquals(700L, clock.time(500, delayMs = 200))
        now = 1_400

        assertEquals(1_100L, clock.time(500, delayMs = 200))
    }

    @Test
    fun playing_clampsToKnownDuration() {
        val clock = clock()
        assertEquals(9_800L, clock.time(9_800))
        now = 1_400

        assertEquals(10_000L, clock.time(9_800))
    }

    @Test
    fun paused_usesExactPositionWithoutExtrapolation() {
        val clock = clock()
        assertEquals(500L, clock.time(500, isPlaying = false))
        now = 1_400

        assertEquals(500L, clock.time(500, isPlaying = false))
    }

    @Test
    fun paused_stillAppliesOffset() {
        val clock = clock()

        assertEquals(300L, clock.time(500, isPlaying = false, delayMs = -200))
    }

    @Test
    fun positionUpdate_reanchorsExtrapolationBaseline() {
        val clock = clock()
        assertEquals(500L, clock.time(500))
        now = 1_900
        assertEquals(1_400L, clock.time(1_400))
        now = 2_000

        assertEquals(1_500L, clock.time(1_400))
    }

    @Test
    fun firstCall_usesPositionAsBaseline() {
        val clock = clock()

        assertEquals(500L, clock.time(500))
    }

    @Test
    fun unknownDuration_onlyClampsLowerBound() {
        val clock = clock()

        assertEquals(0L, clock.time(100, isPlaying = false, delayMs = -500, durationMs = 0))
    }

    @Test
    fun continuousSmallBacktrack_holdsDisplayedTimeAndCatchesUp() {
        val clock = clock()
        assertEquals(1_000L, clock.time(1_000))

        // 下一帧仍用旧锚点外推，届时显示 1350。
        now = 1_350
        assertEquals(1_350L, clock.time(1_000))

        // 250ms tick 姗姗来迟，采样位置比外推值少 151ms：不倒退，保持 1350。
        now = 1_351
        assertEquals(1_350L, clock.time(1_200))
        now = 1_400
        assertEquals(1_350L, clock.time(1_200))

        // 真正播放位置追上后继续前进。
        now = 1_600
        assertEquals(1_500L, clock.time(1_500))
    }

    @Test
    fun largeBackwardJump_isTreatedAsSeekAndMayMoveBack() {
        val clock = clock()
        assertEquals(10_000L, clock.time(10_000, durationMs = 60_000))
        now = 1_250
        assertEquals(10_250L, clock.time(10_250, durationMs = 60_000))

        now = 1_300
        assertEquals(3_000L, clock.time(3_000, durationMs = 60_000))
    }

    @Test
    fun explicitDiscontinuity_reattachesSmallBackwardSeek() {
        val clock = clock()
        assertEquals(1_000L, clock.time(1_000))
        now = 1_250
        assertEquals(1_250L, clock.time(1_250))

        // 小幅主动回跳：仅靠 300ms 阈值会继续停在 1250；离散事件序号变化后允许回退。
        now = 1_251
        assertEquals(1_050L, clock.time(1_050, seq = 1))
    }

    @Test
    fun explicitDiscontinuity_loopToStartIsNotHeldByFloor() {
        val clock = clock()
        assertEquals(9_900L, clock.time(9_900))
        now = 1_250

        assertEquals(0L, clock.time(0, seq = 1))
    }

    @Test
    fun offsetChange_reanchorsImmediately() {
        val clock = clock()
        assertEquals(3_000L, clock.time(3_000))
        now = 1_250

        assertEquals(2_250L, clock.time(3_250, delayMs = -1_000))
    }

    @Test
    fun pauseAndResume_doNotHoldPreviousDisplayedTime() {
        val clock = clock()
        assertEquals(5_000L, clock.time(5_000))
        now = 1_200
        assertEquals(5_100L, clock.time(5_100, isPlaying = false))
        now = 1_250
        assertEquals(5_100L, clock.time(5_100))
        now = 1_500

        assertEquals(5_350L, clock.time(5_350))
    }

    @Test
    fun explicitSmallBackwardSeek_crossesLineBoundary() {
        val timeline = LyricsTimeline.of(
            listOf(
                LyricItem.NormalLyric(content = "第一句", time = 0L, key = "a"),
                LyricItem.NormalLyric(content = "第二句", time = 1_100L, key = "b"),
            ),
        )
        val clock = clock()
        assertEquals(1_250L, clock.time(1_250))
        assertEquals(1, timeline.indexAt(1_250))

        now = 1_251
        assertEquals(1_050L, clock.time(1_050, seq = 1))
        assertEquals(0, timeline.indexAt(1_050))
    }
}
