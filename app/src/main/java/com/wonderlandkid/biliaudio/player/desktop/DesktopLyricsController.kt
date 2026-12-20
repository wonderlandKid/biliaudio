package com.wonderlandkid.biliaudio.player.desktop

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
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
import kotlinx.coroutines.launch

/** 桌面歌词控制器：生命周期、显示条件与歌词行选择；窗口/位置/触摸由同包协作者承担。 */
internal class DesktopLyricsController(
    private val appContext: Context,
    private val player: Player,
    private val playbackController: PlaybackController,
    private val lyricsSession: CurrentLyricsSession,
    private val settingsRepository: SettingsRepository,
    private val appearancePreferences: DesktopLyricsAppearancePreferences,
    private val appForeground: StateFlow<Boolean>,
) {
    private val settings: StateFlow<AppSettings> = settingsRepository.settings
    // 保留单一 scope 的历史生命周期（stop 取消后不重建），调整启动语义风险高，本轮不改。
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
    private val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lineResolver = DesktopLyricsLineResolver()
    private var enabled = false
    private var permissionGranted = false
    private var foreground = false
    private var screenInteractive = true
    private var keyguardLocked = false
    private var playbackStopped = false
    private var playbackEnded = false
    private var playbackFailed = false
    private var started = false
    private var touchSlop = 0
    private var sessionHandle: AutoCloseable? = null
    private val windowHost = DesktopLyricsWindowHost(
        appContext = appContext,
        player = player,
        playbackController = playbackController,
        lyricsSession = lyricsSession,
        settingsRepository = settingsRepository,
        appearancePreferences = appearancePreferences,
        scope = scope,
        isStarted = { started },
        touchSlop = { touchSlop },
        onOverlayPermissionDenied = {
            permissionGranted = false
            updateSessionConsumer()
        },
    )

    @Suppress("DEPRECATION")
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (started) windowHost.refreshAppearance()
        }

        @Suppress("DEPRECATION")
        override fun onLowMemory() = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (started) windowHost.refreshAppearance()
        }
    }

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

        override fun onPlayerError(error: PlaybackException) {
            playbackFailed = true
            playbackEnded = false
            Diag.log(TAG, "playback error ${error.errorCodeName} → hide")
            render()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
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
            Diag.log(TAG, "screen action=${intent?.action} interactive=$screenInteractive keyguard=$keyguardLocked")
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
        // 先取同步快照，避免 collector 首个值到达前误判前台而闪出窗口。
        val current = settings.value
        enabled = current.desktopLyricsEnabled
        windowHost.locked = current.desktopLyricsLocked
        permissionGranted = Settings.canDrawOverlays(appContext)
        foreground = appForeground.value
        screenInteractive = powerManager?.isInteractive ?: true
        keyguardLocked = keyguardManager?.isKeyguardLocked ?: false
        touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
        registerListeners()
        launchObservers()
        val geometry = windowHost.geometry
        Diag.log(TAG, "controller start permission=$permissionGranted interactive=$screenInteractive " +
            "keyguard=$keyguardLocked locked=${windowHost.locked} " +
            "threshold=${geometry.resolveMaxObscuringOpacity()} lockedAlpha=${geometry.lockedAlphaNow()}")
        updateSessionConsumer()
        render()
    }

    private fun registerListeners() {
        player.addListener(playerListener)
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(appContext, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { Diag.log(TAG, "register screen receiver failed", it) }
        runCatching {
            appOpsManager?.startWatchingMode(
                AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                appContext.packageName,
                appOpsListener,
            )
        }.onFailure { Diag.log(TAG, "watch overlay appop failed", it) }
        runCatching { appContext.registerComponentCallbacks(configCallbacks) }
            .onFailure { Diag.log(TAG, "register config callbacks failed", it) }
        runCatching { displayManager?.registerDisplayListener(displayListener, mainHandler) }
            .onFailure { Diag.log(TAG, "register display listener failed", it) }
    }

    private fun launchObservers() {
        scope.launch {
            settings.collect { value ->
                val enabledChanged = enabled != value.desktopLyricsEnabled
                enabled = value.desktopLyricsEnabled
                windowHost.locked = value.desktopLyricsLocked
                if (enabledChanged) updateSessionConsumer()
                if (enabled && !windowHost.dragging) {
                    windowHost.applyLockState()
                    windowHost.positionIfNeeded()
                }
                render()
            }
        }
        scope.launch { appearancePreferences.appearance.collect { windowHost.refreshAppearance() } }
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
        scope.launch { playbackController.state.collect { render() } }
        scope.launch { lyricsSession.uiState.collect { render() } }
    }

    fun stop() {
        if (!started) return
        started = false
        scope.cancel()
        player.removeListener(playerListener)
        runCatching { appContext.unregisterReceiver(screenReceiver) }
        runCatching { appOpsManager?.stopWatchingMode(appOpsListener) }
        runCatching { appContext.unregisterComponentCallbacks(configCallbacks) }
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        sessionHandle?.close()
        sessionHandle = null
        windowHost.tearDown(reason = "controller stop")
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
            windowHost.removeWindow(reason = "disabled or no permission")
            return
        }
        val playback: PlaybackState = playbackController.state.value
        val lyrics: LyricsUiState = lyricsSession.uiState.value
        // 行选择与首帧横向位置用同一个媒体时刻，避免低频状态与实时位置各取一次。
        val positionMs = player.currentPosition
        val lyricTimeMs = LyricsTimeline.effectiveTimeMs(
            positionMs = positionMs,
            delayMs = lyrics.delayMs,
            durationMs = playback.trackDurationMs,
        )
        val line = lineResolver.currentLine(playback, lyrics, lyricTimeMs)
        val input = DesktopLyricsDisplayInput(
            enabled = enabled, permissionGranted = permissionGranted,
            appInForeground = foreground, screenInteractive = screenInteractive,
            keyguardLocked = keyguardLocked, trackId = playback.currentTrack?.id,
            isPlaying = playback.isPlaying, playbackStopped = playbackStopped,
            playbackEnded = playbackEnded, playbackFailed = playbackFailed,
            lyricTrackId = lyrics.trackId.takeIf { it != 0L },
            hasLine = line != null, windowShowing = windowHost.isShowing,
            windowTrackId = windowHost.windowTrackId,
        )
        if (!input.shouldShow) {
            windowHost.removeWindow(reason = "conditions")
            return
        }
        val shown = line ?: return windowHost.removeWindow(reason = "no line")
        windowHost.showOrUpdate(shown, lyricTimeMs)
    }

    private companion object {
        const val TAG = "DesktopLyrics"
    }
}
