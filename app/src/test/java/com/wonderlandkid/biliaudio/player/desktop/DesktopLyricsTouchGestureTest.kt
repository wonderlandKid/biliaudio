package com.wonderlandkid.biliaudio.player.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 锁住触摸序列的阈值、IME 取消与吞事件时序。 */
class DesktopLyricsTouchGestureTest {

    @Test
    fun imeVisibleRejectsDownWithoutStartingSequence() {
        val gesture = DesktopLyricsDragGesture(touchSlop = 8)

        assertFalse(gesture.beginTouch(imeVisible = true))
        assertFalse(gesture.touchDown)
        assertFalse(gesture.dragging)
        assertTrue(gesture.beginTouch(imeVisible = false))
        assertTrue(gesture.touchDown)
    }

    @Test
    fun dragStartsAfterSlopAndClampsHorizontalWithinScreen() {
        val gesture = DesktopLyricsDragGesture(touchSlop = 8)
        var dragStarts = 0
        gesture.beginTouch(imeVisible = false)
        gesture.startGesture(paramsX = 20, paramsY = 100, paramsWidth = 100, rawX = 100f, rawY = 50f)

        assertNull(gesture.move(95f, 58f, screenWidth = { 300 }, onDragStart = { dragStarts++ }))
        assertFalse(gesture.dragging)
        assertEquals(0, dragStarts)

        val moved = gesture.move(111f, 57f, screenWidth = { 300 }, onDragStart = { dragStarts++ })!!
        assertTrue(gesture.dragging)
        assertEquals(1, dragStarts)
        assertEquals(81f, moved.centerX, 0f)
        assertEquals(107, moved.rawTargetY)
        assertEquals(81f, gesture.centerX, 0f)

        val clamped = gesture.move(500f, 40f, screenWidth = { 300 }, onDragStart = { dragStarts++ })!!
        assertEquals(1, dragStarts)
        assertEquals(300f, clamped.centerX, 0f)
        assertEquals(90, clamped.rawTargetY)
        gesture.endTouch()
        gesture.endDrag()
        assertFalse(gesture.touchDown)
        assertFalse(gesture.dragging)
    }

    @Test
    fun imeCancelConsumesRemainingEventsUntilUpOrCancel() {
        val gesture = DesktopLyricsDragGesture(touchSlop = 8)
        gesture.beginTouch(imeVisible = false)

        assertEquals(false, gesture.cancelForIme())
        assertFalse(gesture.touchDown)
        assertTrue(gesture.consumeAfterImeCancel(DesktopTouchAction.MOVE))
        assertTrue(gesture.consumeAfterImeCancel(DesktopTouchAction.UP))
        assertFalse(gesture.consumeAfterImeCancel(DesktopTouchAction.MOVE))
        assertTrue(gesture.beginTouch(imeVisible = false))
        assertTrue(gesture.touchDown)
    }

    @Test
    fun imeCancelDuringDragReportsDragAndSwallowsUntilCancel() {
        val gesture = DesktopLyricsDragGesture(touchSlop = 8)
        gesture.beginTouch(imeVisible = false)
        gesture.startGesture(paramsX = 0, paramsY = 0, paramsWidth = 100, rawX = 50f, rawY = 50f)
        gesture.move(70f, 50f, screenWidth = { 500 }, onDragStart = {})

        assertEquals(true, gesture.cancelForIme())
        assertFalse(gesture.dragging)
        assertFalse(gesture.touchDown)
        assertTrue(gesture.consumeAfterImeCancel(DesktopTouchAction.MOVE))
        assertTrue(gesture.consumeAfterImeCancel(DesktopTouchAction.CANCEL))
        assertFalse(gesture.consumeAfterImeCancel(DesktopTouchAction.MOVE))
        assertEquals(null, gesture.cancelForIme())
    }
}
