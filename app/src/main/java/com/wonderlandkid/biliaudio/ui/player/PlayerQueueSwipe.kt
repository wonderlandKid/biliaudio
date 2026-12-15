package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val QueueSwipeDistance = 48.dp
private val QueueSwipeVelocity = 400.dp

internal fun queueSwipeUp(
    totalDy: Float,
    velocityY: Float,
    distanceThreshold: Float,
    velocityThreshold: Float,
): Boolean = totalDy <= -distanceThreshold ||
    (totalDy < 0f && velocityY <= -velocityThreshold)

internal fun queueSwipeStartAllowed(startY: Float, minStartY: Float): Boolean =
    startY >= minStartY

/**
 * 完全展开封面页的队列上滑手势：仅接收向上拖拽，横向交给分页、纵向向下交给顶部下拉。
 * 局部滚动/进度条等子节点若先消费事件，本手势自动放弃，避免抢触摸。
 * 见 docs/MOTION.md 与 docs/UI_ARCHITECTURE.md。
 */
@Composable
internal fun Modifier.queueSwipeUp(
    minStartY: Dp,
    onSwipeUp: () -> Unit,
): Modifier {
    val latest by rememberUpdatedState(onSwipeUp)
    val density = LocalDensity.current
    val minStartPx = with(density) { minStartY.toPx() }
    val distance = with(density) { QueueSwipeDistance.toPx() }
    val velocity = with(density) { QueueSwipeVelocity.toPx() }
    return pointerInput(minStartPx, distance, velocity) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!queueSwipeStartAllowed(down.position.y, minStartPx)) return@awaitEachGesture
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                if (change.position.y < down.position.y) {
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                }
            } ?: return@awaitEachGesture
            var totalDy = drag.position.y - down.position.y
            val completed = verticalDrag(drag.id) { change ->
                totalDy = change.position.y - down.position.y
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
            }
            if (!completed) return@awaitEachGesture
            val velocityY = tracker.calculateVelocity().y
            if (queueSwipeUp(totalDy, velocityY, distance, velocity)) latest()
        }
    }
}
