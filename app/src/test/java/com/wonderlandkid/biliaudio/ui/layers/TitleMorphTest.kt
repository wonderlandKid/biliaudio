package com.wonderlandkid.biliaudio.ui.layers

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 曲名 overlay 路径的纯函数守卫：起点 / 卡片顶边跟随 / 90% 交接 / 无目标兜底。
 * 视觉阈值见 docs/DECISIONS.md D89。
 */
class TitleMorphTest {

    private val sourceTop = 1493f
    private val sourceMargin = 35f
    private val endMargin = 84f
    private val surfaceTop = 1000f
    private val realTitleTop = surfaceTop + endMargin

    private fun frame(progress: Float, realTop: Float? = realTitleTop) = titleMorphFrame(
        progress = progress,
        sourceTop = sourceTop,
        sourceMargin = sourceMargin,
        endMargin = if (realTop == null) sourceMargin else endMargin,
        surfaceTopPx = surfaceTop,
        realTitleTopPx = realTop,
    )

    @Test
    fun `before ride stays at source rect`() {
        assertEquals(sourceTop, frame(0f).top, 0.01f)
        assertEquals(sourceTop, frame(TitleMorph.RideStart).top, 0.01f)
        assertEquals(0f, frame(TitleMorph.RideStart).sizeProgress, 0.001f)
    }

    @Test
    fun `after ride follows card top and margin`() {
        val progress = 0.30f
        val expected = surfaceTop + sourceMargin + (endMargin - sourceMargin) * progress
        assertEquals(expected, frame(progress).top, 0.01f)
    }

    @Test
    fun `handoff aligns to real title`() {
        val handoff = frame(TitleMorph.RealAlphaStart)
        assertEquals(realTitleTop, handoff.top, 0.01f)
        assertEquals(1f, handoff.sizeProgress, 0.001f)
    }

    @Test
    fun `without target keeps mini style and follows card`() {
        val frame = frame(progress = 0.60f, realTop = null)
        assertEquals(0f, frame.sizeProgress, 0.001f)
        assertEquals(surfaceTop + sourceMargin, frame.top, 0.01f)
    }
}
