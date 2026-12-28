package com.wonderlandkid.biliaudio.ui.player

import com.wonderlandkid.biliaudio.player.spectrum.SeekStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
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
import com.wonderlandkid.biliaudio.player.spectrum.SPECTRUM_BANDS
import com.wonderlandkid.biliaudio.player.spectrum.SPECTRUM_INTERVAL_MS
import com.wonderlandkid.biliaudio.player.spectrum.barLevel
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.rememberAppContainer
import com.wonderlandkid.biliaudio.ui.theme.BiliMotion
import com.wonderlandkid.biliaudio.ui.theme.Spacing
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.produceIn

internal val SeekBarHeight = 64.dp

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

internal fun softenBands(raw: FloatArray) = FloatArray(raw.size) { i ->
    val left = raw[maxOf(i - 1, 0)]
    val right = raw[minOf(i + 1, raw.lastIndex)]
    raw[i] * 0.7f + (left + right) * 0.15f
}

internal fun updateInterval(previous: Float, measured: Float): Float =
    previous * 0.75f + measured.coerceIn(32f, 64f) * 0.25f

// 时长表示走完剩余距离的 90%。每帧只计算两次指数，频段共享系数。
internal fun smoothFrame(current: FloatArray, target: FloatArray, dt: Float, interval: Float): FloatArray {
    val elapsed = -2.302585f * dt * SPECTRUM_INTERVAL_MS / interval
    val rise = exp(elapsed / BiliMotion.SpectrumRiseMs)
    val fall = exp(elapsed / BiliMotion.SpectrumFallMs)
    return FloatArray(target.size) { i ->
        val delta = current[i] - target[i]
        val rest = delta * if (delta < 0f) rise else fall
        if (abs(rest) < 0.001f) target[i] else target[i] + rest
    }
}

private val quiet = FloatArray(SPECTRUM_BANDS)

@Composable
private fun rememberLiveLevels(playing: Boolean, discontinuity: Long): State<FloatArray> {
    val output = remember(discontinuity) { mutableStateOf(quiet) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, playing, discontinuity) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (playing) Diag.log(DiagTag.NOW_PLAYING, "spectrum live session START")
            try {
                val targets = if (playing) LiveSpectrum.levels() else kotlinx.coroutines.flow.flowOf(quiet)
                val samples = targets.conflate().produceIn(this)
                var interval = SPECTRUM_INTERVAL_MS.toFloat()
                var lastSample = 0L
                var reportedGap = false
                fun accept(raw: FloatArray, now: Long): FloatArray {
                    if (lastSample != 0L) {
                        val gap = (now - lastSample) / 1_000_000f
                        interval = updateInterval(interval, gap)
                        if (!reportedGap && gap > 100f) {
                            reportedGap = true
                            Diag.log(DiagTag.NOW_PLAYING, "spectrum sample gapMs=${gap.toInt()}")
                        }
                    }
                    lastSample = now
                    return softenBands(raw)
                }
                for (initial in samples) {
                    var target = accept(initial, System.nanoTime())
                    var lastFrame = 0L
                    while (!output.value.contentEquals(target)) {
                        val frame = withFrameNanos { it }
                        samples.tryReceive().getOrNull()?.let { target = accept(it, System.nanoTime()) }
                        val dt = if (lastFrame == 0L) 8f else ((frame - lastFrame) / 1_000_000f).coerceAtMost(24f)
                        lastFrame = frame
                        output.value = smoothFrame(output.value, target, dt, interval)
                    }
                }
            } finally {
                if (playing) Diag.log(DiagTag.NOW_PLAYING, "spectrum live session STOP")
            }
        }
    }
    return output
}

@Composable
internal fun rememberSeekLevels(state: PlaybackState, visible: Boolean): State<FloatArray?>? {
    val visualization = rememberAppContainer().seekVisualization
    val style by visualization.style.collectAsStateWithLifecycle()
    // 波浪不订阅音频。空 State 表示波浪，State 内的空值表示响度尚未加载。
    if (style == SeekStyle.WAVE) return null
    val live = style == SeekStyle.LIVE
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
    levels: State<FloatArray?>?,
    isPlaying: Boolean,
    trackUid: String?,
    onPreview: (Long?) -> Unit,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val fraction = playbackFraction(positionMs, durationMs)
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
    val trackModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = Spacing.xs)
        .height(SeekBarHeight)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }
        .then(seekGesture)
    if (levels == null) {
        val stroke = Stroke(width = with(LocalDensity.current) { 7.dp.toPx() })
        Box(trackModifier, contentAlignment = Alignment.CenterStart) {
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = played,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                stroke = stroke,
                trackStroke = stroke,
                // 暂停只收振幅，切换 waveSpeed 会让波浪短暂反向。
                amplitude = { if (isPlaying) 1f else 0f },
                wavelength = 26.dp,
            )
        }
        return
    }
    val remaining = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    Spacer(
        modifier = trackModifier.drawWithCache {
                val count = (size.width / 6.dp.toPx()).toInt().coerceIn(1, 160)
                val pitch = size.width / count
                val radius = minOf(2.dp.toPx(), pitch * 0.34f)
                val mid = size.height / 2
                val bars = Path()
                val fallback = spectrumHeights(trackUid.hashCode(), count)
                val maxHalfHeight = (mid - 6.dp.toPx()).coerceAtLeast(radius)
                var previous: FloatArray? = null
                val dotRadius = 2.dp.toPx()
                // 进度只在绘制阶段读取，所有柱子共用一条路径。
                onDrawBehind {
                    val values = levels.value ?: fallback
                    if (previous !== values) {
                        previous = values
                        bars.rewind()
                        for (i in 0 until count) {
                            val x = (i + 0.5f) * pitch
                            val h = maxOf(radius, barLevel(values, i, count) * maxHalfHeight)
                            bars.addRoundRect(RoundRect(x - radius, mid - h, x + radius, mid + h, radius, radius))
                        }
                    }
                    scale(if (rtl) -1f else 1f, 1f) {
                        drawPath(bars, remaining)
                        if (durationMs > 0 && size.width > 0f) {
                            val x = size.width * progress.value
                            clipRect(right = x) { drawPath(bars, played) }
                            val inset = minOf(dotRadius, size.width / 2)
                            drawCircle(
                                color = played,
                                radius = inset,
                                center = androidx.compose.ui.geometry.Offset(
                                    x.coerceIn(inset, size.width - inset),
                                    size.height - dotRadius,
                                ),
                            )
                        }
                    }
                }
            },
    )
}

internal fun playbackFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

internal fun seekFraction(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val distance = if (rtl) width - x else x
    return (distance / width).coerceIn(0f, 1f)
}
