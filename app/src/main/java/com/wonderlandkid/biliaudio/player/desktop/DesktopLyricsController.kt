package com.wonderlandkid.biliaudio.player.desktop

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.model.getSentenceContent
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.lyrics.CurrentLyricsSession
import com.wonderlandkid.biliaudio.player.lyrics.LyricsUiState
import com.wonderlandkid.biliaudio.util.Diag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 桌面歌词唯一窗口的服务端控制器（由 [com.wonderlandkid.biliaudio.player.PlaybackService] 持有）。
 *
 * 只做生命周期和系统窗口：显示条件见 [DesktopLyricsDisplayInput]；歌词内容来自
 * [CurrentLyricsSession] 的当前行。CP4 再补透明样式与拖动/锁定。
 */
class DesktopLyricsController(
    private val appContext: Context,
    private val player: Player,
    private val playbackController: PlaybackController,
    private val lyricsSession: CurrentLyricsSession,
    private val settings: StateFlow<AppSettings>,
    private val appForeground: StateFlow<Boolean>,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
    private val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)

    private var enabled = false
    private var permissionGranted = false
    private var foreground = false
    private var screenInteractive = true
    private var keyguardLocked = false
    private var playbackStopped = false
    private var playbackEnded = false
    private var playbackFailed = false

    private var windowContext: Context? = null
    private var windowManager: WindowManager? = null
    private var windowView: TextView? = null
    private var windowTrackId: Long? = null
    private var addFailedUntilMs = 0L

    private var sessionHandle: AutoCloseable? = null
    private var started = false
    private var parsedCache: ParsedLyrics? = null
    private var timelineCache: LyricsTimeline = LyricsTimeline.Empty

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_ENDED -> {
                    playbackEnded = true
                    playbackStopped = false
                    Diag.log(TAG, "playback ended → hide")
                }

                Player.STATE_IDLE -> {
                    // 切音源会 stop→prepare；playWhenReady 仍为 true 时不当作停止。
                    playbackStopped = !player.playWhenReady
                    if (playbackStopped) Diag.log(TAG, "playback stopped → hide")
                }

                Player.STATE_BUFFERING, Player.STATE_READY -> {
                    playbackStopped = false
                    playbackEnded = false
                    playbackFailed = false
                }
            }
            render()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                playbackStopped = false
                playbackEnded = false
                playbackFailed = false
            }
            render()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            playbackFailed = true
            playbackEnded = false
            Diag.log(TAG, "playback error ${error.errorCodeName} → hide")
            render()
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            playbackEnded = false
            playbackFailed = false
            playbackStopped = false
            render()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenInteractive = false
                Intent.ACTION_SCREEN_ON -> screenInteractive = powerManager?.isInteractive ?: true
                Intent.ACTION_USER_PRESENT -> {
                    screenInteractive = true
                    keyguardLocked = keyguardManager?.isKeyguardLocked ?: false
                }
            }
            keyguardLocked = keyguardManager?.isKeyguardLocked ?: keyguardLocked
            Diag.log(
                TAG,
                "screen action=${intent?.action} interactive=$screenInteractive keyguard=$keyguardLocked",
            )
            render()
        }
    }

    private val appOpsListener = object : AppOpsManager.OnOpChangedListener {
        override fun onOpChanged(op: String?, packageName: String?) {
            // AppOps 回调在 binder 线程；窗口和会话消费者都回到主线程处理。
            scope.launch {
                if (!started) return@launch
                val granted = Settings.canDrawOverlays(appContext)
                if (granted != permissionGranted) {
                    permissionGranted = granted
                    Diag.log(TAG, "overlay permission changed granted=$granted")
                    updateSessionConsumer()
                    render()
                }
            }
        }
    }

    fun start() {
        if (started) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Diag.log(TAG, "desktop lyrics unsupported below API 26")
            return
        }
        started = true
        // 先取同步快照，避免 collector 还没发出首个值前把前台误判成后台而闪出窗口。
        enabled = settings.value.desktopLyricsEnabled
        permissionGranted = Settings.canDrawOverlays(appContext)
        foreground = appForeground.value
        screenInteractive = powerManager?.isInteractive ?: true
        keyguardLocked = keyguardManager?.isKeyguardLocked ?: false

        player.addListener(playerListener)
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(
                appContext,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onFailure { Diag.log(TAG, "register screen receiver failed", it) }

        runCatching {
            appOpsManager?.startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                appContext.packageName,
                appOpsListener,
            )
        }.onFailure { Diag.log(TAG, "watch overlay appop failed", it) }

        scope.launch {
            settings.map { it.desktopLyricsEnabled }.distinctUntilChanged().collect { value ->
                enabled = value
                updateSessionConsumer()
                render()
            }
        }
        scope.launch {
            appForeground.collect { value ->
                foreground = value
                // 前后台切换（含从系统授权页返回）都复核实际授权。
                val granted = Settings.canDrawOverlays(appContext)
                if (granted != permissionGranted) {
                    permissionGranted = granted
                    updateSessionConsumer()
                }
                render()
            }
        }
        scope.launch {
            playbackController.state.collect {
                render()
            }
        }
        scope.launch {
            lyricsSession.uiState.collect { state ->
                render()
            }
        }
        Diag.log(
            TAG,
            "controller start permission=$permissionGranted interactive=$screenInteractive keyguard=$keyguardLocked",
        )
        updateSessionConsumer()
        render()
    }

    fun stop() {
        if (!started) return
        started = false
        scope.cancel()
        player.removeListener(playerListener)
        runCatching { appContext.unregisterReceiver(screenReceiver) }
        runCatching { appOpsManager?.stopWatchingMode(appOpsListener) }
        sessionHandle?.close()
        sessionHandle = null
        removeWindow(reason = "controller stop")
        windowContext = null
        windowManager = null
        Diag.log(TAG, "controller stop")
    }

    private fun updateSessionConsumer() {
        val shouldConsume = enabled && permissionGranted
        if (shouldConsume && sessionHandle == null) {
            sessionHandle = lyricsSession.acquire()
            Diag.log(TAG, "lyrics consumer acquire")
        } else if (!shouldConsume && sessionHandle != null) {
            sessionHandle?.close()
            sessionHandle = null
            Diag.log(TAG, "lyrics consumer release")
        }
    }

    private fun render() {
        if (!started) return
        if (!enabled || !permissionGranted) {
            removeWindow(reason = "disabled or no permission")
            return
        }
        val playback: PlaybackState = playbackController.state.value
        val lyrics: LyricsUiState = lyricsSession.uiState.value
        val line = currentLine(playback, lyrics)
        val input = DesktopLyricsDisplayInput(
            enabled = enabled,
            permissionGranted = permissionGranted,
            appInForeground = foreground,
            screenInteractive = screenInteractive,
            keyguardLocked = keyguardLocked,
            trackId = playback.currentTrack?.id,
            isPlaying = playback.isPlaying,
            playbackStopped = playbackStopped,
            playbackEnded = playbackEnded,
            playbackFailed = playbackFailed,
            lyricTrackId = lyrics.trackId.takeIf { lyrics.trackId != 0L },
            hasLine = line != null,
            windowShowing = windowView != null,
            windowTrackId = windowTrackId,
        )
        if (!input.shouldShow) {
            removeWindow(reason = "conditions")
            return
        }
        val shown = line ?: return removeWindow(reason = "no line")
        showOrUpdate(shown)
    }

    private fun currentLine(playback: PlaybackState, lyrics: LyricsUiState): DesktopLine? {
        val track = playback.currentTrack ?: return null
        if (lyrics.trackId != track.id || lyrics.suppressed) return null
        val parsed = lyrics.parsed ?: return null
        if (!parsed.isSynced || parsed.lines.isEmpty()) return null
        val timeline = timelineFor(parsed)
        val time = LyricsTimeline.effectiveTimeMs(
            positionMs = playback.positionMs,
            delayMs = lyrics.delayMs,
            durationMs = playback.trackDurationMs,
        )
        val item = timeline.lineAt(time) ?: return null
        val text = when (item) {
            is LyricItem.NormalLyric -> item.content
            is LyricItem.WordsLyric -> item.getSentenceContent()
        }.trim()
        if (text.isBlank()) return null
        return DesktopLine(trackId = track.id, text = text)
    }

    private fun timelineFor(parsed: ParsedLyrics): LyricsTimeline {
        if (parsed !== parsedCache) {
            parsedCache = parsed
            timelineCache = LyricsTimeline.of(parsed.lines)
        }
        return timelineCache
    }

    private fun showOrUpdate(line: DesktopLine) {
        val now = SystemClock.elapsedRealtime()
        if (now < addFailedUntilMs) return
        val existing = windowView
        if (existing != null) {
            if (windowTrackId != line.trackId) {
                removeWindow(reason = "track changed")
                return
            }
            if (existing.text.toString() != line.text) {
                existing.text = line.text
                Diag.log(TAG, "line update track=${line.trackId}")
            }
            return
        }

        // 添加前再读一次实际授权；系统撤权时已有窗口由 AppOps/系统回收兜底。
        if (!Settings.canDrawOverlays(appContext)) {
            permissionGranted = false
            updateSessionConsumer()
            removeWindow(reason = "permission denied")
            return
        }
        try {
            val context = windowContext ?: createWindowContext()?.also { windowContext = it }
            val wm = windowManager
                ?: context?.getSystemService(WindowManager::class.java)?.also { windowManager = it }
            checkNotNull(context) { "window context unavailable" }
            checkNotNull(wm) { "window manager unavailable" }
            val view = createTextView(context, line.text)
            val params = createLayoutParams(context)
            wm.addView(view, params)
            windowView = view
            windowTrackId = line.trackId
            Diag.log(TAG, "window show track=${line.trackId}")
        } catch (error: Exception) {
            addFailedUntilMs = now + ADD_FAIL_BACKOFF_MS
            Diag.log(TAG, "window add FAILED ${error.javaClass.simpleName}: ${error.message}", error)
        }
    }

    private fun removeWindow(reason: String) {
        val view = windowView ?: return
        windowView = null
        windowTrackId = null
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "window remove failed reason=$reason", it) }
        Diag.log(TAG, "window hide reason=$reason")
    }

    private fun createWindowContext(): Context? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return appContext
        val displayManager = appContext.getSystemService(DisplayManager::class.java)
        val display: Display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        return appContext.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun createTextView(context: Context, text: String): TextView {
        val density = context.resources.displayMetrics.density
        return TextView(context).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(
                (16 * density).toInt(),
                (10 * density).toInt(),
                (16 * density).toInt(),
                (10 * density).toInt(),
            )
            maxWidth = (context.resources.displayMetrics.widthPixels - (48 * density).toInt()).coerceAtLeast(0)
            background = GradientDrawable().apply {
                cornerRadius = 14 * density
                setColor(0xCC000000.toInt())
            }
            contentDescription = "桌面歌词"
        }
    }

    private fun createLayoutParams(context: Context): WindowManager.LayoutParams {
        val density = context.resources.displayMetrics.density
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (120 * density).toInt()
            title = "DesktopLyrics"
        }
    }

    private data class DesktopLine(val trackId: Long, val text: String)

    private companion object {
        const val TAG = "DesktopLyrics"
        const val ADD_FAIL_BACKOFF_MS = 5_000L
    }
}
