package com.wonderlandkid.biliaudio.player.desktop

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.model.LyricItem
import com.wonderlandkid.biliaudio.data.model.ParsedLyrics
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.PlaybackState
import com.wonderlandkid.biliaudio.player.lyrics.CurrentLyricsSession
import com.wonderlandkid.biliaudio.player.lyrics.LyricsUiState
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * 负责显示条件、窗口生命周期、拖动/位置恢复与锁定触摸穿透；歌词正文来自
 * [CurrentLyricsSession] 的当前行。系统窗口始终单实例、主线程管理。
 */
class DesktopLyricsController(
    private val appContext: Context,
    private val player: Player,
    private val playbackController: PlaybackController,
    private val lyricsSession: CurrentLyricsSession,
    private val settingsRepository: SettingsRepository,
    private val appForeground: StateFlow<Boolean>,
) {

    private val settings: StateFlow<AppSettings> = settingsRepository.settings
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
    private val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val inputManager = appContext.getSystemService(InputManager::class.java)

    private var enabled = false
    private var locked = false
    private var permissionGranted = false
    private var foreground = false
    private var screenInteractive = true
    private var keyguardLocked = false
    private var playbackStopped = false
    private var playbackEnded = false
    private var playbackFailed = false

    private var windowContext: Context? = null
    private var windowManager: WindowManager? = null
    private var windowView: DesktopLyricsWindowView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var windowLine: DesktopLine? = null
    private var actionsView: DesktopLyricsActionsView? = null
    private var actionsParams: WindowManager.LayoutParams? = null
    private var scrollFramePending = false
    private val scrollFrame = Runnable {
        scrollFramePending = false
        refreshScroll()
    }
    private var cachedItem: LyricItem? = null
    private var cachedContent: DesktopLyricsContent? = null
    private var lastLineWidthLimitPx = -1
    private var addFailedUntilMs = 0L
    private var dragging = false
    private var textFontScale = 1f

    private var sessionHandle: AutoCloseable? = null
    private var started = false
    private var parsedCache: ParsedLyrics? = null
    private var timelineCache: LyricsTimeline = LyricsTimeline.Empty

    private val mainHandler = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (!started) return
            textFontScale = newConfig.fontScale
            updateTextMetrics()
            positionWindowIfNeeded()
        }

        @Suppress("DEPRECATION")
        override fun onLowMemory() = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (!started) return
            updateTextMetrics()
            positionWindowIfNeeded()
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
        val current = settings.value
        enabled = current.desktopLyricsEnabled
        locked = current.desktopLyricsLocked
        permissionGranted = Settings.canDrawOverlays(appContext)
        foreground = appForeground.value
        screenInteractive = powerManager?.isInteractive ?: true
        keyguardLocked = keyguardManager?.isKeyguardLocked ?: false
        textFontScale = appContext.resources.configuration.fontScale
        touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop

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

        runCatching {
            appContext.registerComponentCallbacks(configCallbacks)
        }.onFailure { Diag.log(TAG, "register config callbacks failed", it) }

        runCatching {
            displayManager?.registerDisplayListener(displayListener, mainHandler)
        }.onFailure { Diag.log(TAG, "register display listener failed", it) }

        scope.launch {
            settings.map { it.desktopLyricsEnabled }.distinctUntilChanged().collect { value ->
                enabled = value
                updateSessionConsumer()
                render()
            }
        }
        scope.launch {
            settings.collect { value ->
                locked = value.desktopLyricsLocked
                if (!dragging) {
                    applyWindowLockState()
                    positionWindowIfNeeded()
                }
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
            lyricsSession.uiState.collect {
                render()
            }
        }
        Diag.log(
            TAG,
            "controller start permission=$permissionGranted interactive=$screenInteractive " +
                "keyguard=$keyguardLocked locked=$locked " +
                "threshold=${resolveMaxObscuringOpacity()} lockedAlpha=${lockedAlphaNow()}",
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
        runCatching { appContext.unregisterComponentCallbacks(configCallbacks) }
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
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
            windowTrackId = windowLine?.trackId,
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
        val index = timeline.indexAt(time)
        val item = timeline.lines.getOrNull(index) ?: return null
        val content = contentFor(item) ?: return null
        val nextTime = timeline.lines.getOrNull(index + 1)?.time
        val trackEnd = playback.trackDurationMs.takeIf { it > 0L }?.let { duration ->
            LyricsTimeline.effectiveTimeMs(duration, lyrics.delayMs, duration)
        }
        val endMs = when {
            nextTime != null && trackEnd != null -> minOf(nextTime, trackEnd)
            nextTime != null -> nextTime
            trackEnd != null -> trackEnd
            else -> maxOf(item.time + DEFAULT_LAST_LINE_MS, (item as? LyricItem.WordsLyric)?.endTime ?: 0L)
        }
        return DesktopLine(track.id, item, content, endMs.coerceAtLeast(item.time))
    }

    /** 同一行持续数秒时避免每个播放状态 tick 重做译文选择和内容模型。 */
    private fun contentFor(item: LyricItem): DesktopLyricsContent? {
        if (item === cachedItem) return cachedContent
        val content = desktopLyricsContent(item)
        cachedItem = item
        cachedContent = content
        return content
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
            if (windowLine?.trackId != line.trackId) {
                removeWindow(reason = "track changed")
                return
            }
            if (windowLine != line) {
                val wasBilingual = existing.hasTranslation
                existing.render(line.content, line.item, line.endMs)
                windowLine = line
                updateWindowWidth(existing)
                if (wasBilingual != existing.hasTranslation) {
                    Diag.log(TAG, "window bilingual=${existing.hasTranslation} track=${line.trackId}")
                }
            }
            refreshScroll()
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
            val view = DesktopLyricsWindowView(context).apply {
                render(line.content, line.item, line.endMs)
                updateTextMetrics(textFontScale)
                setLineWidthLimit(lineWidthLimitPx())
            }
            val params = createLayoutParams(locked).apply {
                width = view.preferredWindowWidthPx()
            }
            view.alpha = 0f
            wm.addView(view, params)
            windowView = view
            windowParams = params
            windowLine = line
            attachDrag(view)
            view.setOnApplyWindowInsetsListener { _, insets ->
                positionWindowIfNeeded()
                insets
            }
            view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                positionWindowIfNeeded()
                refreshScroll()
            }
            view.requestApplyInsets()
            view.post {
                if (windowView === view) {
                    positionWindowIfNeeded()
                    view.alpha = 1f
                    // post() 可能早于首次 layout；下一帧再按真实宽高定位。
                    view.postOnAnimation {
                        if (windowView === view && !dragging) positionWindowIfNeeded()
                    }
                }
            }
            val safe = safeDisplayBounds()
            Diag.log(
                TAG,
                "window show track=${line.trackId} bilingual=${line.content.translation != null} " +
                    "safe=${safe.left},${safe.top},${safe.right},${safe.bottom} locked=$locked alpha=${params.alpha}",
            )
        } catch (error: Exception) {
            addFailedUntilMs = now + ADD_FAIL_BACKOFF_MS
            Diag.log(TAG, "window add FAILED ${error.javaClass.simpleName}: ${error.message}", error)
        }
    }

    private fun refreshScroll() {
        val view = windowView ?: return
        val playback = playbackController.state.value
        val time = LyricsTimeline.effectiveTimeMs(
            player.currentPosition,
            lyricsSession.uiState.value.delayMs,
            playback.trackDurationMs,
        )
        val canScroll = view.updateScroll(time) && player.isPlaying
        if (canScroll && !scrollFramePending) {
            scrollFramePending = true
            view.postOnAnimation(scrollFrame)
        } else if (!canScroll && scrollFramePending) {
            view.removeCallbacks(scrollFrame)
            scrollFramePending = false
        }
    }

    private fun removeWindow(reason: String) {
        removeActions()
        val view = windowView ?: return
        view.removeCallbacks(scrollFrame)
        scrollFramePending = false
        windowView = null
        windowParams = null
        windowLine = null
        lastLineWidthLimitPx = -1
        dragging = false
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "window remove failed reason=$reason", it) }
        Diag.log(TAG, "window hide reason=$reason")
    }

    /** 内容变化后同步显式窗口宽度；高度由 WRAP_CONTENT 和 layout 监听重新定位。 */
    private fun updateWindowWidth(view: DesktopLyricsWindowView) {
        if (windowView !== view) return
        val params = windowParams ?: return
        val desiredWidth = view.preferredWindowWidthPx()
        if (params.width == desiredWidth) return
        val desired = copyWindowParams(params).apply { width = desiredWidth }
        if (updateWindowParams(view, desired, "width")) {
            windowParams = desired
        }
    }

    private fun applyWindowLockState() {
        val view = windowView ?: return
        val params = windowParams ?: return
        if (locked) removeActions()
        val flags = overlayFlags(locked)
        val alpha = if (locked) lockedAlphaNow() else 1f
        if (params.flags == flags && params.alpha == alpha) return
        val desired = copyWindowParams(params).apply {
            this.flags = flags
            this.alpha = alpha
        }
        if (updateWindowParams(view, desired, "lock state")) {
            windowParams = desired
            Diag.log(TAG, "window locked=$locked alpha=$alpha")
        }
    }

    private fun toggleActions() {
        if (actionsView != null) {
            removeActions()
            return
        }
        val context = windowContext ?: return
        val wm = windowManager ?: return
        val view = DesktopLyricsActionsView(
            context,
            onClose = {
                Diag.log(TAG, "overlay close action")
                writeOverlaySetting("close") { settingsRepository.setDesktopLyricsEnabled(false) }
            },
            onLock = {
                Diag.log(TAG, "overlay lock action")
                removeActions()
                writeOverlaySetting("lock") { settingsRepository.setDesktopLyricsLocked(true) }
            },
        )
        view.updateTextMetrics(textFontScale)
        val params = actionsLayout(view, createLayoutParams(lockedAtAdd = false, title = "DesktopLyricsActions"))
            ?: return
        runCatching { wm.addView(view, params) }
            .onSuccess {
                actionsView = view
                actionsParams = params
                Diag.log(TAG, "actions expanded")
            }
            .onFailure { Diag.log(TAG, "actions add failed", it) }
    }

    private fun writeOverlaySetting(action: String, update: suspend () -> Unit) {
        scope.launch {
            runCatching { update() }
                .onFailure { Diag.log(TAG, "overlay $action failed", it) }
        }
    }

    private fun actionsLayout(
        actions: DesktopLyricsActionsView,
        params: WindowManager.LayoutParams,
    ): WindowManager.LayoutParams? {
        val lyrics = windowView ?: return null
        val lyricsParams = windowParams ?: return null
        if (lyrics.width <= 0 || lyrics.height <= 0) return null
        val safe = safeDisplayBounds()
        val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
        actions.measure(
            View.MeasureSpec.makeMeasureSpec(available.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(available.height, View.MeasureSpec.AT_MOST),
        )
        val lyricsBounds = DesktopLyricsBounds(
            lyricsParams.x, lyricsParams.y, lyricsParams.x + lyrics.width, lyricsParams.y + lyrics.height,
        )
        val gap = (ACTIONS_GAP_DP * appContext.resources.displayMetrics.density).roundToInt()
        val point = desktopLyricsActionsPoint(available, lyricsBounds, actions.measuredWidth, actions.measuredHeight, gap)
            ?: return null
        return copyWindowParams(params).apply {
            x = point.x
            y = point.y
            width = actions.measuredWidth
            height = actions.measuredHeight
        }
    }

    private fun positionActionsIfNeeded() {
        val view = actionsView ?: return
        val params = actionsParams ?: return
        val desired = actionsLayout(view, params) ?: return removeActions()
        if (params.x == desired.x && params.y == desired.y &&
            params.width == desired.width && params.height == desired.height
        ) return
        runCatching { windowManager?.updateViewLayout(view, desired) }
            .onSuccess { actionsParams = desired }
            .onFailure {
                Diag.log(TAG, "actions update failed", it)
                removeActions()
            }
    }

    private fun removeActions() {
        val view = actionsView ?: return
        actionsView = null
        actionsParams = null
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "actions remove failed", it) }
        Diag.log(TAG, "actions collapsed")
    }

    private fun positionWindowIfNeeded() {
        val view = windowView ?: return
        if (dragging || view.width <= 0 || view.height <= 0) return
        val safe = safeDisplayBounds()
        // LayoutParams 的 x/y 以系统给 overlay 的 parent frame 为原点（已扣状态栏/导航/挖孔）；
        // 位置计算使用该可用区域的局部坐标，避免把 inset 再加一次。
        val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
        val density = appContext.resources.displayMetrics.density
        val limit = lineWidthLimitPx(available)
        if (limit != lastLineWidthLimitPx) {
            lastLineWidthLimitPx = limit
            view.setLineWidthLimit(limit)
            updateWindowWidth(view)
        }
        val params = windowParams ?: return
        val state = settings.value
        val margin = (DEFAULT_BOTTOM_MARGIN_DP * density).roundToInt()
        val point = desktopLyricsPoint(
            available = available,
            viewWidth = view.width,
            viewHeight = view.height,
            savedXFraction = state.desktopLyricsXFraction,
            savedYFraction = state.desktopLyricsYFraction,
            bottomMarginPx = margin,
        )
        if (params.x != point.x || params.y != point.y) {
            val desired = copyWindowParams(params).apply {
                x = point.x
                y = point.y
            }
            if (updateWindowParams(view, desired, "position")) {
                windowParams = desired
            }
        }
        positionActionsIfNeeded()
    }

    /**
     * 所有窗口更新都走这里：失败时清理失效窗口并退避，避免拖动/授权变化时把异常抛到主线程。
     * 成功后由调用方替换 windowParams，防止更新失败却留下已改写的缓存参数。
     */
    private fun updateWindowParams(
        view: View,
        desired: WindowManager.LayoutParams,
        reason: String,
    ): Boolean {
        if (windowView !== view) return false
        val wm = windowManager ?: return false
        return runCatching { wm.updateViewLayout(view, desired) }
            .onFailure { error ->
                addFailedUntilMs = SystemClock.elapsedRealtime() + ADD_FAIL_BACKOFF_MS
                Diag.log(TAG, "window update FAILED reason=$reason ${error.javaClass.simpleName}: ${error.message}", error)
                if (windowView === view) {
                    removeWindow(reason = "window update failed: $reason")
                }
            }
            .isSuccess
    }

    private fun lineWidthLimitPx(): Int = lineWidthLimitPx(safeDisplayBounds())

    private fun safeDisplayBounds(): DesktopLyricsBounds {
        val size = displaySize()
        val full = DesktopLyricsBounds(0, 0, size.first, size.second)
        val insets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // overlay 的 rootWindowInsets 在 parent frame 内常为 0；用 WindowMetrics 的系统栏 inset。
            windowManager?.currentWindowMetrics?.windowInsets
                ?: windowView?.rootWindowInsets
        } else {
            windowView?.rootWindowInsets
        } ?: return full
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val barInsets = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            safeBounds(
                full,
                barInsets.left,
                barInsets.top,
                barInsets.right,
                barInsets.bottom,
            )
        } else {
            @Suppress("DEPRECATION")
            var left = insets.systemWindowInsetLeft
            @Suppress("DEPRECATION")
            var top = insets.systemWindowInsetTop
            @Suppress("DEPRECATION")
            var right = insets.systemWindowInsetRight
            @Suppress("DEPRECATION")
            var bottom = insets.systemWindowInsetBottom
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.cutout?.let { cutout ->
                    left = maxOf(left, cutout.safeInsetLeft)
                    top = maxOf(top, cutout.safeInsetTop)
                    right = maxOf(right, cutout.safeInsetRight)
                    bottom = maxOf(bottom, cutout.safeInsetBottom)
                }
            }
            safeBounds(full, left, top, right, bottom)
        }
    }

    private fun safeBounds(
        full: DesktopLyricsBounds,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): DesktopLyricsBounds {
        val safe = DesktopLyricsBounds(
            left = full.left + left.coerceAtLeast(0),
            top = full.top + top.coerceAtLeast(0),
            right = full.right - right.coerceAtLeast(0),
            bottom = full.bottom - bottom.coerceAtLeast(0),
        )
        return if (safe.width > 0 && safe.height > 0) safe else full
    }

    private fun attachDrag(view: View) {
        view.setOnTouchListener { _, event ->
            if (locked || windowView !== view) return@setOnTouchListener false
            val params = windowParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    dragStartX = params.x
                    dragStartY = params.y
                    dragDownRawX = event.rawX
                    dragDownRawY = event.rawY
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!dragging) {
                        val moved = abs(event.rawX - dragDownRawX) > touchSlop ||
                            abs(event.rawY - dragDownRawY) > touchSlop
                        if (!moved) return@setOnTouchListener true
                        // 超过触摸阈值才进入拖动；轻点只展开操作区。
                        dragging = true
                        removeActions()
                        Diag.log(TAG, "drag start")
                    }
                    // x/y 是 parent frame 内的局部坐标，拖动增量仍用全局 raw 坐标。
                    val safe = safeDisplayBounds()
                    val minX = 0
                    val maxX = (safe.width - view.width).coerceAtLeast(minX)
                    val minY = 0
                    val maxY = (safe.height - view.height).coerceAtLeast(minY)
                    val x = (dragStartX + (event.rawX - dragDownRawX)).roundToInt().coerceIn(minX, maxX)
                    val y = (dragStartY + (event.rawY - dragDownRawY)).roundToInt().coerceIn(minY, maxY)
                    if (params.x != x || params.y != y) {
                        val desired = copyWindowParams(params).apply {
                            this.x = x
                            this.y = y
                        }
                        if (!updateWindowParams(view, desired, "drag")) {
                            return@setOnTouchListener true
                        }
                        windowParams = desired
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        Diag.log(TAG, "drag end")
                        // 保持 dragging=true 直到位置落库，避免异步写入前被旧设置吸回默认位置。
                        persistPosition(view, windowParams ?: params) { dragging = false }
                    } else {
                        toggleActions()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        persistPosition(view, windowParams ?: params) { dragging = false }
                    } else {
                        dragging = false
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun persistPosition(
        view: View,
        params: WindowManager.LayoutParams,
        onFinished: () -> Unit,
    ) {
        if (windowView !== view) {
            onFinished()
            return
        }
        val safe = safeDisplayBounds()
        val rangeX = (safe.width - view.width).coerceAtLeast(0)
        val rangeY = (safe.height - view.height).coerceAtLeast(0)
        val xFraction = if (rangeX > 0) params.x.toFloat() / rangeX else 0f
        val yFraction = if (rangeY > 0) params.y.toFloat() / rangeY else 0f
        scope.launch {
            try {
                runCatching {
                    settingsRepository.setDesktopLyricsPosition(
                        xFraction.coerceIn(0f, 1f),
                        yFraction.coerceIn(0f, 1f),
                    )
                }.onFailure { Diag.log(TAG, "persist window position failed", it) }
            } finally {
                onFinished()
            }
        }
    }

    private fun createWindowContext(): Context? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return appContext
        val display: Display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        return appContext.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    private fun displaySize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds: Rect? = windowManager?.currentWindowMetrics?.bounds
            if (bounds != null) return bounds.width() to bounds.height()
        }
        val metrics = appContext.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private fun updateTextMetrics() {
        val view = windowView ?: return
        view.updateTextMetrics(textFontScale)
        actionsView?.updateTextMetrics(textFontScale)
        val limit = lineWidthLimitPx(safeDisplayBounds())
        lastLineWidthLimitPx = limit
        view.setLineWidthLimit(limit)
        updateWindowWidth(view)
    }

    private fun lineWidthLimitPx(available: DesktopLyricsBounds): Int {
        val density = appContext.resources.displayMetrics.density
        return (available.width - (WINDOW_HORIZONTAL_MARGIN_DP * density).toInt()).coerceAtLeast(0)
    }

    private fun copyWindowParams(source: WindowManager.LayoutParams): WindowManager.LayoutParams =
        WindowManager.LayoutParams().apply { copyFrom(source) }

    private fun overlayFlags(locked: Boolean): Int =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0

    private fun createLayoutParams(
        lockedAtAdd: Boolean,
        title: String = "DesktopLyrics",
    ): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            overlayFlags(lockedAtAdd),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            alpha = if (lockedAtAdd) lockedAlphaNow() else 1f
            this.title = title
        }

    /**
     * API31+ 的公开接口返回输入框架当前允许的最大遮挡透明度；每次锁定/首次添加时取实时值，
     * 避免开发者选项或系统策略改动后仍使用旧值。低版本无此限制，返回 1。
     */
    private fun resolveMaxObscuringOpacity(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 1f
        val threshold = runCatching {
            inputManager?.maximumObscuringOpacityForTouch
        }.getOrNull() ?: 1f
        return threshold.takeIf { it.isFinite() && it in 0f..1f } ?: 1f
    }

    private fun lockedAlphaNow(): Float = lockedAlphaForThreshold(resolveMaxObscuringOpacity())

    private var dragStartX = 0
    private var dragStartY = 0
    private var dragDownRawX = 0f
    private var dragDownRawY = 0f
    private var touchSlop = 0

    private data class DesktopLine(
        val trackId: Long,
        val item: LyricItem,
        val content: DesktopLyricsContent,
        val endMs: Long,
    )

    private companion object {
        const val TAG = "DesktopLyrics"
        const val ADD_FAIL_BACKOFF_MS = 5_000L
        const val DEFAULT_BOTTOM_MARGIN_DP = 240f
        const val WINDOW_HORIZONTAL_MARGIN_DP = 48f
        const val ACTIONS_GAP_DP = 4f
        const val DEFAULT_LAST_LINE_MS = 4_000L
    }
}
