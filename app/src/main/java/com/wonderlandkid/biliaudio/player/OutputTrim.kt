package com.wonderlandkid.biliaudio.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlin.math.pow

internal enum class OutputType(val key: String, val label: String) {
    Speaker("speaker", "扬声器"), Wired("wired", "有线耳机"), Usb("usb", "USB 音频"),
    Bluetooth("bluetooth", "蓝牙音频"), Other("other", "其他输出")
}

internal fun outputType(type: Int): OutputType = when (type) {
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> OutputType.Speaker
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> OutputType.Wired
    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputType.Usb
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID -> OutputType.Bluetooth
    else -> OutputType.Other
}

internal data class Trim(val output: OutputType, val step: Int) {
    val db = step * 0.5
    val gain = 10.0.pow(db / 20).toFloat()

    companion object { val range = -12..0 }
}

internal class OutputTrim(context: Context, scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("output_trim", Context.MODE_PRIVATE)
    private val audio = checkNotNull(context.getSystemService(AudioManager::class.java))
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private val current = MutableStateFlow(saved(route()))
    val state = current.asStateFlow()

    init {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(devices: Array<AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(devices: Array<AudioDeviceInfo>) = refresh()
        }
        audio.registerAudioDeviceCallback(callback, main)
        scope.coroutineContext.job.invokeOnCompletion { audio.unregisterAudioDeviceCallback(callback) }
    }

    private fun saved(type: OutputType) = Trim(type, prefs.getInt(type.key, 0).coerceIn(Trim.range))

    fun adjust(output: OutputType, step: Int) {
        if (output != current.value.output) return
        val next = step.coerceIn(Trim.range)
        if (next == current.value.step) return
        prefs.edit().putInt(output.key, next).apply()
        current.value = Trim(output, next)
    }

    fun refresh() {
        val type = route()
        if (type == current.value.output) return
        current.value = saved(type)
        Diag.log("Play", "output=$type trimDb=${current.value.db}")
    }

    // 暂停时 AudioTrack 可能没有路由。旧系统只能根据已连接的输出估计，开播后由实际音路校准。
    private fun route(): OutputType {
        track?.routedDevice?.let { return outputType(it.type) }
        if (Build.VERSION.SDK_INT >= 33) {
            val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            audio.getAudioDevicesForAttributes(media).firstOrNull()?.let { return outputType(it.type) }
        }
        val connected = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { outputType(it.type) }
        return listOf(OutputType.Usb, OutputType.Wired, OutputType.Bluetooth).firstOrNull { it in connected }
            ?: OutputType.Speaker
    }

    // 只监听 Media3 自己的 AudioTrack，不新建音轨，也不干预系统路由。
    @androidx.annotation.OptIn(UnstableApi::class)
    fun provider(context: Context): AudioOutputProvider {
        val delegate = AudioTrackAudioOutputProvider.Builder(context).build()
        return object : ForwardingAudioOutputProvider(delegate) {
            override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
                val output = delegate.getAudioOutput(config)
                val audioTrack = output.audioTrack
                val listener = AudioRouting.OnRoutingChangedListener { if (track === it) refresh() }
                audioTrack.addOnRoutingChangedListener(listener, main)
                return object : ForwardingAudioOutput(output) {
                    override fun play() {
                        super.play()
                        main.post {
                            track = audioTrack
                            refresh()
                        }
                    }

                    override fun release() {
                        audioTrack.removeOnRoutingChangedListener(listener)
                        main.post { if (track === audioTrack) track = null }
                        super.release()
                    }
                }
            }
        }
    }
}
