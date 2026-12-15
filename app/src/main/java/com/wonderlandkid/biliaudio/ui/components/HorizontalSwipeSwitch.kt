package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal enum class HorizontalSwipeDirection { Previous, Next, None }

private val SwipeDistance = 48.dp
private val SwipeVelocity = 400.dp

internal fun horizontalSwipeDirection(
    totalDx: Float,
    velocityX: Float,
    distanceThreshold: Float,
    velocityThreshold: Float,
): HorizontalSwipeDirection {
    val fling = when {
        velocityX <= -velocityThreshold -> HorizontalSwipeDirection.Next
        velocityX >= velocityThreshold -> HorizontalSwipeDirection.Previous
        else -> null
    }
    if (fling != null) return fling
    return when {
        totalDx <= -distanceThreshold -> HorizontalSwipeDirection.Next
        totalDx >= distanceThreshold -> HorizontalSwipeDirection.Previous
        else -> HorizontalSwipeDirection.None
    }
}

/**
 * 横向滑动切换，只消费水平拖拽：点击继续交给子组件，纵向拖动交给外层滚动。
 * 阈值同时接受距离和快速轻扫，避免与点击、纵向滚动互相抢占。
 */
@Composable
internal fun Modifier.horizontalSwipeSwitch(
    enabled: Boolean = true,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
): Modifier {
    if (!enabled) return this
    val next by rememberUpdatedState(onSwipeNext)
    val previous by rememberUpdatedState(onSwipePrevious)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(LocalDensity.current) { SwipeDistance.toPx() }
    val velocity = with(LocalDensity.current) { SwipeVelocity.toPx() }
    return pointerInput(enabled, rtl, distance, velocity) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
            } ?: return@awaitEachGesture
            var totalDx = drag.position.x - down.position.x
            val completed = horizontalDrag(drag.id) { change ->
                totalDx = change.position.x - down.position.x
                change.consume()
                tracker.addPosition(change.uptimeMillis, change.position)
            }
            if (!completed) return@awaitEachGesture
            val velocityX = tracker.calculateVelocity().x
            val direction = horizontalSwipeDirection(
                totalDx = if (rtl) -totalDx else totalDx,
                velocityX = if (rtl) -velocityX else velocityX,
                distanceThreshold = distance,
                velocityThreshold = velocity,
            )
            when (direction) {
                HorizontalSwipeDirection.Next -> next()
                HorizontalSwipeDirection.Previous -> previous()
                HorizontalSwipeDirection.None -> Unit
            }
        }
    }
}
