package com.wonderlandkid.biliaudio.player.loudness

import android.content.Context
import android.os.Handler
import androidx.media3.common.Format
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.*
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource

/** 输入可能已预读下一曲。只在解码器真正输出新流时切换增益及分析时间原点。 */
@UnstableApi
internal class LoudnessRenderer(
    context: Context, factory: MediaCodecAdapter.Factory, selector: MediaCodecSelector,
    fallback: Boolean, handler: Handler, listener: AudioRendererEventListener,
    sink: AudioSink, private val output: GainSink,
) : MediaCodecAudioRenderer(context, factory, selector, fallback, handler, listener, sink) {
    private data class Stream(val ticket: Ticket?, val origin: Long)
    private val streams = linkedMapOf<Pair<Long, Long>, Stream>()

    override fun onStreamChanged(
        formats: Array<out Format>, startPositionUs: Long, offsetUs: Long, mediaPeriodId: MediaSource.MediaPeriodId,
    ) {
        val index = timeline.getIndexOfPeriod(mediaPeriodId.periodUid)
        if (index != -1) {
            val period = timeline.getPeriod(index, Timeline.Period())
            val item = timeline.getWindow(period.windowIndex, Timeline.Window()).mediaItem
            streams[startPositionUs to offsetUs] = Stream((item.localConfiguration?.tag as? Ticket)?.forStream(),
                offsetUs - period.positionInWindowUs)
        }
        super.onStreamChanged(formats, startPositionUs, offsetUs, mediaPeriodId)
    }

    override fun onOutputStreamOffsetUsChanged(outputStreamOffsetUs: Long) {
        val stream = streams.remove(outputStreamStartPositionUs to outputStreamOffsetUs)
        output.attach(stream?.ticket, stream?.origin ?: outputStreamOffsetUs)
        super.onOutputStreamOffsetUsChanged(outputStreamOffsetUs)
    }

    override fun onDisabled() {
        streams.clear()
        super.onDisabled()
    }
}
