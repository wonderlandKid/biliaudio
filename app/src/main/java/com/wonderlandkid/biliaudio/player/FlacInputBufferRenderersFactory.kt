package com.wonderlandkid.biliaudio.player

import android.content.Context
import com.wonderlandkid.biliaudio.player.loudness.*
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.audio.AudioSink
import com.wonderlandkid.biliaudio.player.spectrum.LiveSpectrum
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import com.wonderlandkid.biliaudio.util.Diag

/**
 * 平台 FLAC 解码器默认只声明 32 KB 输入缓冲，而 B 站 Hi-Res 的单个压缩 FLAC 帧可以更大；
 * Media3 在样本超过缓冲时只会跳过样本并刷新解码器，不会报播放错误，表现为进度卡住。
 *
 * 实测 API 36：MediaCodec 会按 [MediaFormat.KEY_MAX_INPUT_SIZE] 分配输入缓冲，因此这里对
 * FLAC 抬高该值。设置失败或设备不接受时再走媒体项级的普通音质恢复（见 PlaybackEngine）。
 */
internal const val FLAC_MIN_INPUT_BUFFER_BYTES = 1 shl 20

/** 输入缓冲目标值（纯函数，便于单测）：不缩小已有更大的请求。 */
internal fun flacInputBufferSize(configuredBytes: Int): Int =
    if (configuredBytes < FLAC_MIN_INPUT_BUFFER_BYTES) FLAC_MIN_INPUT_BUFFER_BYTES else configuredBytes

/** 给音频渲染器换上会抬高 FLAC 输入缓冲的 MediaCodec 适配器工厂。 */
@OptIn(UnstableApi::class)
internal class FlacInputBufferRenderersFactory(context: Context, private val normalization: Normalization? = null) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean, audioSink: AudioSink, eventHandler: android.os.Handler,
        eventListener: AudioRendererEventListener, out: ArrayList<Renderer>,
    ) {
        if (normalization == null) {
            super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector,
                enableDecoderFallback, audioSink, eventHandler, eventListener, out)
            return
        }
        val gain = GainSink(audioSink, normalization)
        out.add(LoudnessRenderer(context, getCodecAdapterFactory(), mediaCodecSelector, enableDecoderFallback,
            eventHandler, eventListener, LiveSpectrum.Sink(gain), gain))
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink? = super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
        ?.let { if (normalization == null) LiveSpectrum.Sink(it) else it }

    override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory =
        FlacInputBufferAdapterFactory(super.getCodecAdapterFactory())
}

@OptIn(UnstableApi::class)
internal class FlacInputBufferAdapterFactory(
    private val delegate: MediaCodecAdapter.Factory,
) : MediaCodecAdapter.Factory {
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        val mediaFormat = configuration.mediaFormat
        if (configuration.format.sampleMimeType == MimeTypes.AUDIO_FLAC) {
            val configured = if (mediaFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                mediaFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else {
                0
            }
            val target = flacInputBufferSize(configured)
            if (target != configured) {
                mediaFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, target)
                Diag.log("Play", "flac input buffer ${configured}->$target")
            }
        }
        return delegate.createAdapter(configuration)
    }
}
