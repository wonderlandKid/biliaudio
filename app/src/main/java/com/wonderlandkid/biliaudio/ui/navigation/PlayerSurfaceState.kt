package com.wonderlandkid.biliaudio.ui.navigation

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.diagNumber
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.ui.player.PlayerPage
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 播放器表面（迷你条 ↔ 全屏）的连续展开状态与拖拽/收敛规则。
 *
 * 状态生命周期与 AppNavHost 绑定：进度/拖拽位移只在宿主重组间保持，页面与待展开目标
 * 仍由 AppNavHost 以 rememberSaveable 持有并传入。
 */
@Composable
internal fun rememberPlayerSurfaceState(
    scope: CoroutineScope,
    screenHeightPx: Int,
    onOpenTargetChanged: (Boolean) -> Unit,
): PlayerSurfaceState {
    val height by rememberUpdatedState(screenHeightPx)
    val updateTarget by rememberUpdatedState(onOpenTargetChanged)
    return remember(scope) {
        PlayerSurfaceState(scope, { height }, { open -> updateTarget(open) })
    }
}

@Composable
internal fun Modifier.playerDrag(
    surface: PlayerSurfaceState,
    page: PlayerPage,
): Modifier {
    val dragState = rememberDraggableState { delta -> surface.onDrag(delta) }
    return this.draggable(
        state = dragState,
        orientation = Orientation.Vertical,
        onDragStarted = { surface.onDragStarted(page) },
        onDragStopped = { velocity -> surface.onDragStopped(velocity) },
    )
}

internal class PlayerSurfaceState(
    private val scope: CoroutineScope,
    private val screenHeightPx: () -> Int,
    private val onOpenTargetChanged: (Boolean) -> Unit,
) {
    // 0f = 迷你条，1f = 全屏播放页；拖拽期间实时变化
    var progress by mutableFloatStateOf(0f)
        private set
    var dragTravelPx by mutableFloatStateOf(0f)
    var dragging by mutableStateOf(false)
        private set
    private var settleJob by mutableStateOf<Job?>(null)

    val isSettling: Boolean
        get() = settleJob?.isActive == true

    fun animateTo(open: Boolean, velocity: Float = 0f, source: String = "click") {
        if (settleJob?.isActive == true) {
            Diag.log(
                DiagTag.SHELL,
                "settle CANCEL source=$source at=${diagProgress(progress)}",
            )
        }
        settleJob?.cancel()
        onOpenTargetChanged(open)
        val startedAtMs = SystemClock.elapsedRealtime()
        Diag.log(
            DiagTag.SHELL,
            "settle START source=$source open=$open from=${diagProgress(progress)} " +
                "v=${diagNumber(velocity)}",
        )
        settleJob = scope.launch {
            Animatable(progress).animateTo(
                targetValue = if (open) 1f else 0f,
                animationSpec = spring(
                    // 临界阻尼：不回弹/不过冲，避免松手后「闪一下」；
                    // 配合较小初始速度，让惯性自然收敛而不是瞬间到顶。
                    dampingRatio = 1f,
                    stiffness = 380f,
                    visibilityThreshold = 0.001f,
                ),
                initialVelocity = velocity.coerceIn(-2.5f, 2.5f),
            ) { progress = value.coerceIn(0f, 1f) }
            val reached = progress
            progress = if (open) 1f else 0f
            Diag.log(
                DiagTag.SHELL,
                "settle END source=$source open=$open reached=${diagProgress(reached)} " +
                    "forced=${diagProgress(progress)} " +
                    "ms=${SystemClock.elapsedRealtime() - startedAtMs}",
            )
        }
    }

    fun onDrag(delta: Float) {
        if (settleJob?.isActive == true) {
            Diag.log(
                DiagTag.SHELL,
                "settle CANCEL source=drag at=${diagProgress(progress)}",
            )
        }
        settleJob?.cancel()
        progress = (progress - delta / dragDistance()).coerceIn(0f, 1f)
    }

    fun onDragStarted(page: PlayerPage) {
        dragging = true
        Diag.log(
            DiagTag.SHELL,
            "drag START progress=${diagProgress(progress)} page=$page",
        )
    }

    fun onDragStopped(velocity: Float) {
        dragging = false
        // 方向 + 速度 + 预测最终位置共同决定，保留松手瞬间的惯性：
        // 用 220ms 的位移预测，避免「慢慢拖到一半松手」时被硬阈值瞬间甩到顶/底。
        val progressVelocity = -velocity / dragDistance()
        val projected = (progress + progressVelocity * 0.22f).coerceIn(0f, 1f)
        val byVelocity = velocity < -600f || velocity > 600f
        val open = when {
            velocity < -600f -> true
            velocity > 600f -> false
            else -> projected >= 0.5f
        }
        Diag.log(
            DiagTag.SHELL,
            "drag STOP progress=${diagProgress(progress)} v=${diagNumber(velocity)} " +
                "projected=${diagProgress(projected)} " +
                "rule=${if (byVelocity) "velocity" else "projected"} open=$open",
        )
        animateTo(open, progressVelocity, source = "drag")
    }

    private fun dragDistance(): Float = if (dragTravelPx > 0f) {
        dragTravelPx
    } else {
        screenHeightPx().coerceAtLeast(1).toFloat()
    }
}
