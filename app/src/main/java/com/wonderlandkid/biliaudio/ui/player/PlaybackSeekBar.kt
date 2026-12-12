package com.wonderlandkid.biliaudio.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.spectrum.LiveSpectrum
import com.wonderlandkid.biliaudio.player.spectrum.barLevel
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.produceIn

internal val SeekBarHeight = 48.dp

// 装饰波形只依赖曲目和宽度，在线播放无需提前读取音频。
internal fun spectrumHeights(seed: Int, count: Int): FloatArray {
    val random = Random(seed)
    var envelope = 0.5f
    return FloatArray(count) { index ->
        if (index % 5 == 0) envelope = random.nextFloat()
        0.18f + (0.32f + 0.5f * envelope) * random.nextFloat()
    }
}

internal fun seekAcknowledged(target: Long, actual: Long): Boolean =
    actual == target || (actual > target && actual - target <= 250L)

internal fun spectrumStep(current: Float, target: Float, elapsedMs: Float): Float {
    val response = if (target > current) BiliMotion.SpectrumRiseMs else BiliMotion.SpectrumFallMs
    val next = target + (current - target) * exp(-elapsedMs / response)
    return if (abs(next - target) < 0.004f) target else next
}

private val quiet = FloatArray(64)

@Composable
private fun rememberLiveLevels(playing: Boolean, discontinuity: Long): State<FloatArray> {
    val output = remember(discontinuity) { mutableStateOf(quiet) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, playing, discontinuity) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val targets = if (playing) LiveSpectrum.levels() else kotlinx.coroutines.flow.flowOf(quiet)
            val samples = targets.conflate().produceIn(this)
            for (initial in samples) {
                var target = initial
                var lastFrame = 0L
                // 新数据只替换目标，不取消已安排的绘制帧。稳定后挂起等待下一次采样。
                while (!output.value.contentEquals(target)) {
                    val frame = withFrameNanos { it }
                    samples.tryReceive().getOrNull()?.let { target = it }
                    val dt = if (lastFrame == 0L) 8f else ((frame - lastFrame) / 1_000_000f).coerceAtMost(40f)
                    lastFrame = frame
                    val current = output.value
                    output.value = FloatArray(target.size) { spectrumStep(current[it], target[it], dt) }
                }
            }
        }
    }
    return output
}

@Composable
internal fun rememberSeekLevels(state: PlaybackState, visible: Boolean): State<FloatArray?> {
    val visualization = rememberAppContainer().seekVisualization
    val live by visualization.realtime.collectAsStateWithLifecycle()
    val track = state.currentTrack
    if (!visible || track == null) return rememberUpdatedState(if (live) quiet else null)
    return androidx.compose.runtime.key(track.uid, track.playbackStartMs, track.durationMs, live) {
        if (live) {
            rememberLiveLevels(state.isPlaying, state.positionDiscontinuitySeq)
        } else {
            remember(track) { visualization.waveform(track) }.collectAsStateWithLifecycle(initialValue = null)
        }
    }
}

@Composable
internal fun PlaybackSeekBar(
    levels: State<FloatArray?>,
    trackUid: String?,
    onPreview: (Long?) -> Unit,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val progress = rememberUpdatedState(fraction)

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestSeek = rememberUpdatedState(onSeek)
    val seekGesture = if (enabled && durationMs > 0) {
        Modifier.pointerInput(trackUid, durationMs, rtl) {
            fun update(x: Float): Long {
                val value = seekFraction(x, size.width, rtl)
                val target = (value.toDouble() * durationMs).toLong()
                onPreview(target)
                return target
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                try {
                    update(down.position.x)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val target = update(change.position.x)
                        change.consume()
                        if (!change.pressed) {
                            latestSeek.value(target)
                            break
                        }
                    }
                } finally {
                    onPreview(null)
                }
            }
        }
    } else {
        Modifier
    }

    val played = MaterialTheme.colorScheme.primary
    val remaining = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xs)
            .height(SeekBarHeight)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
            .then(seekGesture)
            .drawWithCache {
                val count = (size.width / 5.dp.toPx()).toInt().coerceIn(1, 160)
                val pitch = size.width / count
                val radius = minOf(1.65.dp.toPx(), pitch * 0.34f)
                val mid = size.height / 2
                val bars = Path()
                val fallback = spectrumHeights(trackUid.hashCode(), count)
                val maxHeight = 16.dp.toPx()
                var previous: FloatArray? = null
                val cursor = 2.dp.toPx()
                // 进度只在绘制阶段读取，所有柱子共用一条路径。
                onDrawBehind {
                    val values = levels.value ?: fallback
                    if (previous !== values) {
                        previous = values
                        bars.rewind()
                        for (i in 0 until count) {
                            val x = (i + 0.5f) * pitch
                            val h = maxOf(radius, barLevel(values, i, count) * maxHeight)
                            bars.addRoundRect(RoundRect(x - radius, mid - h, x + radius, mid + h, radius, radius))
                        }
                    }
                    scale(if (rtl) -1f else 1f, 1f) {
                        drawPath(bars, remaining)
                        if (durationMs > 0 && size.width > 0f) {
                            val x = size.width * progress.value
                            clipRect(right = x) { drawPath(bars, played) }
                            val left = (x - cursor).coerceIn(0f, maxOf(0f, size.width - cursor * 2))
                            drawRoundRect(
                                color = played,
                                topLeft = androidx.compose.ui.geometry.Offset(left, mid - 18.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(cursor * 2, 36.dp.toPx()),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cursor),
                            )
                        }
                    }
                }
            },
    )
}

internal fun seekFraction(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val distance = if (rtl) width - x else x
    return (distance / width).coerceIn(0f, 1f)
}
