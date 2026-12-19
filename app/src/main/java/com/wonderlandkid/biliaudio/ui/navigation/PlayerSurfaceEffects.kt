package com.wonderlandkid.biliaudio.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.diagProgress
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.delay

/**
 * 播放器表面的诊断与兜底收敛：路由日志、曲目清空强制收起、无手指/无归位动画的卡住告警。
 * 返回挂在 AppLayerHost 上的全局指针观察 Modifier（只读不消费事件）。
 */
@Composable
internal fun Modifier.playerSurfaceEffects(
    surface: PlayerSurfaceState,
    currentRoute: String?,
    showMiniPlayer: Boolean,
    isTrackMissing: () -> Boolean,
): Modifier {
    // 维测：路由切换时记录播放器表面状态（每次路由变化一条，便于还原现场）。
    LaunchedEffect(currentRoute) {
        Diag.log(
            DiagTag.SHELL,
            "route=${currentRoute ?: "?"} progress=${diagProgress(surface.progress)} " +
                "hasTrack=${!isTrackMissing()} " +
                "miniVisible=${showMiniPlayer || surface.progress > 0.001f}",
        )
    }

    // 兜底：曲目被清空（队列播完/停止）时如果进度还停在中间值——例如最后一个曲目恰好在
    // 拖拽过程中结束，迷你条内容被移出组合会让进行中的拖拽节点被销毁、onDragStopped 丢失——
    // 这里主动收敛回迷你条，避免播放器表面卡在半展开状态。
    val trackMissing = isTrackMissing()
    LaunchedEffect(trackMissing) {
        if (trackMissing && surface.progress > 0.001f) {
            Diag.log(
                DiagTag.SHELL,
                "track cleared with progress=${diagProgress(surface.progress)} → force collapse",
            )
            delay(120)
            if (isTrackMissing() && surface.progress > 0.001f) {
                surface.animateTo(false, source = "trackCleared")
            }
        }
    }

    // 维测：全局观察「是否有手指按住」（只读不消费事件），用于识别 progress 卡在中间值、
    // 既没有手指也没有归位动画的异常状态（v0.57.0 修过的手势节点被销毁问题会留下这种现场）。
    var pointerDown by remember { mutableStateOf(false) }
    val pointerWatcher = this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.any { it.pressed }
                if (down != pointerDown) pointerDown = down
            }
        }
    }
    LaunchedEffect(pointerDown) {
        if (pointerDown) return@LaunchedEffect
        delay(600)
        if (!pointerDown && surface.progress in 0.002f..0.998f && !surface.isSettling) {
            Diag.log(
                DiagTag.SHELL,
                "WARN progress stranded=${diagProgress(surface.progress)} " +
                    "(no pointer / no settle) route=${currentRoute ?: "?"} " +
                    "hasTrack=${!isTrackMissing()} " +
                    "visible=${showMiniPlayer || surface.progress > 0.001f}",
            )
        }
    }
    return pointerWatcher
}
