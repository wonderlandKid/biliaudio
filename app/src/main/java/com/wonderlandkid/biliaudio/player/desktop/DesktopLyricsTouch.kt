package com.wonderlandkid.biliaudio.player.desktop

import android.view.MotionEvent
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class DesktopTouchAction { DOWN, MOVE, UP, CANCEL, OTHER }
internal data class DesktopTouchMove(val centerX: Float, val rawTargetY: Int)

/** 单次触摸序列的状态机：拖动阈值、拖动坐标与 IME 取消后的事件吞掉规则。 */
internal class DesktopLyricsDragGesture(private val touchSlop: Int) {
    var dragging: Boolean = false
        private set
    var touchDown: Boolean = false
        private set
    private var cancelledByIme = false
    private var startCenterX = 0f
    private var startY = 0
    private var downRawX = 0f
    private var downRawY = 0f
    var centerX: Float = 0f
        private set

    fun beginTouch(imeVisible: Boolean): Boolean {
        if (imeVisible) return false
        cancelledByIme = false
        touchDown = true
        return true
    }

    fun startGesture(paramsX: Int, paramsY: Int, paramsWidth: Int, rawX: Float, rawY: Float) {
        dragging = false
        startCenterX = paramsX + paramsWidth / 2f
        startY = paramsY
        downRawX = rawX
        downRawY = rawY
    }

    /** 键盘弹出时已取消当前手势：吞掉本序列剩余事件，UP/CANCEL 后解除。 */
    fun consumeAfterImeCancel(action: DesktopTouchAction): Boolean {
        if (!cancelledByIme) return false
        if (action == DesktopTouchAction.UP || action == DesktopTouchAction.CANCEL) {
            cancelledByIme = false
            touchDown = false
        }
        return true
    }

    /** null 表示无活动触摸；false 为按压被取消，true 为拖动被取消。 */
    fun cancelForIme(): Boolean? {
        if (!touchDown && !dragging) return null
        val wasDragging = dragging
        dragging = false
        touchDown = false
        cancelledByIme = true
        return wasDragging
    }

    fun move(
        rawX: Float, rawY: Float, screenWidth: () -> Int, onDragStart: () -> Unit,
    ): DesktopTouchMove? {
        if (!dragging) {
            if (abs(rawX - downRawX) <= touchSlop && abs(rawY - downRawY) <= touchSlop) return null
            dragging = true
            centerX = startCenterX
            onDragStart()
        }
        // x/y 是 parent frame 内的局部坐标，拖动增量仍用全局 raw 坐标。
        centerX = (startCenterX + rawX - downRawX).coerceIn(0f, screenWidth().toFloat())
        return DesktopTouchMove(centerX, (startY + (rawY - downRawY)).roundToInt())
    }

    fun endTouch() {
        touchDown = false
    }

    fun endDrag() {
        dragging = false
    }
}

/** 把 View 触摸事件接到拖动状态机，窗口位置更新交给 [DesktopLyricsWindowHost]。 */
internal class DesktopLyricsTouchHandler(
    private val host: DesktopLyricsWindowHost,
    private val view: DesktopLyricsWindowView,
    touchSlop: Int,
) {
    private val gesture = DesktopLyricsDragGesture(touchSlop)

    val dragging: Boolean get() = gesture.dragging
    val centerX: Float get() = gesture.centerX
    fun attach() {
        view.setOnTouchListener { _, event ->
            if (host.locked || !host.isCurrentView(view)) return@setOnTouchListener false
            val action = event.toTouchAction()
            if (action == DesktopTouchAction.DOWN && !gesture.beginTouch(host.imeVisible)) {
                return@setOnTouchListener false
            }
            if (gesture.consumeAfterImeCancel(action)) return@setOnTouchListener true
            val params = host.windowParams ?: return@setOnTouchListener false
            when (action) {
                DesktopTouchAction.DOWN -> {
                    gesture.startGesture(params.x, params.y, params.width, event.rawX, event.rawY)
                    true
                }
                DesktopTouchAction.MOVE -> {
                    handleMove(params, event)
                    true
                }
                DesktopTouchAction.UP, DesktopTouchAction.CANCEL -> {
                    gesture.endTouch()
                    if (gesture.dragging) {
                        if (action == DesktopTouchAction.UP) Diag.log(TAG, "drag end")
                        // 保持 dragging=true 直到位置落库，避免异步写入前被旧设置吸回默认位置。
                        host.persistPosition(view, host.windowParams ?: params) { gesture.endDrag() }
                    } else if (action == DesktopTouchAction.UP) {
                        host.togglePalette()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun handleMove(params: android.view.WindowManager.LayoutParams, event: MotionEvent) {
        var safe: DesktopLyricsBounds? = null
        val move = gesture.move(event.rawX, event.rawY, { host.safeDisplayBounds().also { safe = it }.width }) {
            // 超过触摸阈值才进入拖动；轻点只展开调色盘。
            host.removePalette()
            Diag.log(TAG, "drag start")
        } ?: return
        host.dragWindow(view, params, move, safe!!)
    }

    fun cancelForIme(): Boolean? = gesture.cancelForIme()

    private fun MotionEvent.toTouchAction(): DesktopTouchAction = when (actionMasked) {
        MotionEvent.ACTION_DOWN -> DesktopTouchAction.DOWN
        MotionEvent.ACTION_MOVE -> DesktopTouchAction.MOVE
        MotionEvent.ACTION_UP -> DesktopTouchAction.UP
        MotionEvent.ACTION_CANCEL -> DesktopTouchAction.CANCEL
        else -> DesktopTouchAction.OTHER
    }

    private companion object {
        const val TAG = "DesktopLyrics"
    }
}
