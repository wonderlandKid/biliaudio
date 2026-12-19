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
import kotlinx.coroutines.launch

/**
 * 桌面歌词唯一窗口的服务端控制器（由 [com.wonderlandkid.biliaudio.player.PlaybackService] 持有）。
 *
 * 负责显示条件、窗口生命周期、拖动/位置恢复与锁定触摸穿透；歌词正文来自
 * [CurrentLyricsSession] 的当前行。系统窗口始终单实例、主线程管理。
 */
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
    private var paletteView: DesktopLyricsPaletteView? = null
    private var paletteParams: WindowManager.LayoutParams? = null
    private var scrollFramePending = false
    private val scrollFrame = Runnable {
        scrollFramePending = false
        refreshScroll()
    }
    private var cachedItem: LyricItem? = null
    private var cachedContent: DesktopLyricsContent? = null
    private var previewWidthPercent: Int? = null
    private var addFailedUntilMs = 0L
    private var dragging = false
    /** 已接收 ACTION_DOWN、尚未收到 UP/CANCEL 的触摸序列。 */
    private var touchDown = false
    /** 键盘弹出时已取消当前手势，吞掉本序列剩余的 MOVE/UP/CANCEL，避免误触调色盘或落库。 */
    private var dragCancelledByIme = false

    private var sessionHandle: AutoCloseable? = null
    private var started = false
    private var parsedCache: ParsedLyrics? = null
    private var timelineCache: LyricsTimeline = LyricsTimeline.Empty
    /** 输入法可见高度（display 坐标，0 = 未显示）；用于临时把词窗抬到键盘上方。 */
    private var imeBottomPx = 0
    private val imePollRunnable = object : Runnable {
        override fun run() {
            if (!started || windowView == null) return
            if (refreshImeInset()) positionWindowIfNeeded()
            mainHandler.postDelayed(this, IME_POLL_INTERVAL_MS)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Suppress("DEPRECATION")
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (!started) return
            refreshAppearance()
        }

        @Suppress("DEPRECATION")
        override fun onLowMemory() = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (!started) return
            refreshAppearance()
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
            settings.collect { value ->
                val enabledChanged = enabled != value.desktopLyricsEnabled
                enabled = value.desktopLyricsEnabled
                locked = value.desktopLyricsLocked
                if (enabledChanged) updateSessionConsumer()
                if (enabled && !dragging) {
                    applyWindowLockState()
                    positionWindowIfNeeded()
                }
                render()
            }
        }
        scope.launch {
            appearancePreferences.appearance.collect {
                refreshAppearance()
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
        // 行选择与首帧横向位置用同一个媒体时刻，避免低频状态与实时位置各取一次。
        val positionMs = player.currentPosition
        val lyricTimeMs = LyricsTimeline.effectiveTimeMs(
            positionMs = positionMs,
            delayMs = lyrics.delayMs,
            durationMs = playback.trackDurationMs,
        )
        val line = currentLine(playback, lyrics, lyricTimeMs)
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
        showOrUpdate(shown, lyricTimeMs)
    }

    /**
     * overlay 窗口收不到 IME inset 的常规分发，但 WindowMetrics 的全局 inset 能看到输入法高度。
     * 用低频轮询取得键盘顶边，键盘打开/关闭各重算一次位置；不写入设置。
     */
    private fun refreshImeInset(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val bottom = windowManager?.currentWindowMetrics?.windowInsets
            ?.getInsets(WindowInsets.Type.ime())?.bottom?.coerceAtLeast(0) ?: 0
        if (bottom == imeBottomPx) return false
        imeBottomPx = bottom
        Diag.log(TAG, "ime inset bottom=$bottom")
        if (bottom > 0 && (touchDown || dragging)) {
            // 键盘在手势中途出现：从 DOWN 起取消整段触摸序列，后续事件只消费不处理，
            // 再从保存位置重算避让。未跨过拖动阈值的按压也不能在松手时打开调色盘。
            val wasDragging = dragging
            dragging = false
            touchDown = false
            dragCancelledByIme = true
            Diag.log(TAG, if (wasDragging) "drag cancelled by ime" else "press cancelled by ime")
        }
        if (bottom > 0) removePalette()
        return true
    }

    private fun startImePolling() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        mainHandler.removeCallbacks(imePollRunnable)
        mainHandler.post(imePollRunnable)
    }

    private fun stopImePolling() {
        mainHandler.removeCallbacks(imePollRunnable)
    }

    /** 键盘顶边在 overlay 局部坐标中的位置；无输入法时 null。 */
    private fun imeTopLocalPx(): Int? {
        if (imeBottomPx <= 0) return null
        val safe = safeDisplayBounds()
        val keyboardTop = (displaySize().second - imeBottomPx).coerceAtLeast(0)
        return (keyboardTop - safe.top).coerceAtLeast(0)
    }

    private fun currentLine(playback: PlaybackState, lyrics: LyricsUiState, timeMs: Long): DesktopLine? {
        val track = playback.currentTrack ?: return null
        if (lyrics.trackId != track.id || lyrics.suppressed) return null
        val parsed = lyrics.parsed ?: return null
        if (!parsed.isSynced || parsed.lines.isEmpty()) return null
        val timeline = timelineFor(parsed)
        val index = timeline.indexAt(timeMs)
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

    private fun showOrUpdate(line: DesktopLine, timeMs: Long) {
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
                // 切行首帧：新行与选行所用的时间样本一起渲染，横向进度不继承上一行。
                existing.render(line.content, line.item, line.endMs, timeMs)
                windowLine = line
                positionWindowIfNeeded()
                if (wasBilingual != existing.hasTranslation) {
                    Diag.log(TAG, "window bilingual=${existing.hasTranslation} track=${line.trackId}")
                }
                refreshScroll(timeMs)
            } else {
                refreshScroll()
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
            val view = DesktopLyricsWindowView(context, appearancePreferences.appearance.value).apply {
                render(line.content, line.item, line.endMs, timeMs)
                updateWidthLimit(this, safeDisplayBounds().width)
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
            refreshImeInset()
            startImePolling()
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

    private fun refreshScroll(timeMs: Long? = null) {
        val view = windowView ?: return
        val playback = playbackController.state.value
        val time = timeMs ?: LyricsTimeline.effectiveTimeMs(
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
        stopImePolling()
        imeBottomPx = 0
        val view = windowView
        windowView = null
        removePalette()
        if (view == null) return
        view.removeCallbacks(scrollFrame)
        scrollFramePending = false
        windowParams = null
        windowLine = null
        dragging = false
        touchDown = false
        dragCancelledByIme = false
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "window remove failed reason=$reason", it) }
        Diag.log(TAG, "window hide reason=$reason")
    }

    private fun applyWindowLockState() {
        val view = windowView ?: return
        val params = windowParams ?: return
        if (locked) removePalette()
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

    private fun togglePalette() {
        if (paletteView != null) {
            removePalette()
            return
        }
        val context = windowContext ?: return
        val wm = windowManager ?: return
        val view = DesktopLyricsPaletteView(
            context,
            onColorSelected = appearancePreferences::setColor,
            onSizeDelta = appearancePreferences::adjustSize,
            onWidthPreview = { percent ->
                if (paletteView != null && imeBottomPx == 0 && !locked) {
                    previewWidthPercent = percent
                    positionWindowIfNeeded()
                }
            },
            onWidthSelected = { percent ->
                if (paletteView != null && imeBottomPx == 0 && !locked) {
                    previewWidthPercent = null
                    if (percent != appearancePreferences.appearance.value.widthPercent) {
                        appearancePreferences.setWidthPercent(percent)
                        Diag.log(TAG, "window width saved percent=$percent")
                    }
                    positionWindowIfNeeded()
                }
            },
        )
        view.render(appearancePreferences.appearance.value)
        val params = paletteLayout(view, createLayoutParams(lockedAtAdd = false, title = "DesktopLyricsPalette"))
            ?: return
        runCatching { wm.addView(view, params) }
            .onSuccess {
                paletteView = view
                paletteParams = params
                Diag.log(TAG, "palette expanded")
            }
            .onFailure { Diag.log(TAG, "palette add failed", it) }
    }

    private fun paletteLayout(
        palette: DesktopLyricsPaletteView,
        params: WindowManager.LayoutParams,
    ): WindowManager.LayoutParams? {
        val lyrics = windowView ?: return null
        val lyricsParams = windowParams ?: return null
        val safe = safeDisplayBounds()
        val imeTop = imeTopLocalPx()
        val availableBottom = if (imeTop != null) minOf(safe.height, imeTop) else safe.height
        val available = DesktopLyricsBounds(0, 0, safe.width, availableBottom)
        palette.adaptToWidth(available.width)
        palette.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val lyricsBounds = DesktopLyricsBounds(
            lyricsParams.x, lyricsParams.y, lyricsParams.x + lyricsParams.width, lyricsParams.y + lyrics.preferredHeight,
        )
        val gap = (PALETTE_GAP_DP * appContext.resources.displayMetrics.density).roundToInt()
        val point = desktopLyricsPalettePoint(
            available, lyricsBounds, palette.measuredWidth, palette.measuredHeight, gap,
        ) ?: return null
        return copyWindowParams(params).apply {
            x = point.x
            y = point.y
            width = palette.measuredWidth
            height = palette.measuredHeight
        }
    }

    private fun positionPaletteIfNeeded() {
        val view = paletteView ?: return
        val params = paletteParams ?: return
        val desired = paletteLayout(view, params) ?: return removePalette()
        if (params.x == desired.x && params.y == desired.y &&
            params.width == desired.width && params.height == desired.height
        ) return
        runCatching { windowManager?.updateViewLayout(view, desired) }
            .onSuccess { paletteParams = desired }
            .onFailure {
                Diag.log(TAG, "palette update failed", it)
                removePalette()
            }
    }

    private fun removePalette() {
        val view = paletteView ?: return
        paletteView = null
        paletteParams = null
        val wasPreviewingWidth = previewWidthPercent != null
        previewWidthPercent = null
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "palette remove failed", it) }
        Diag.log(TAG, "palette collapsed")
        if (wasPreviewingWidth) positionWindowIfNeeded()
    }

    private fun positionWindowIfNeeded() {
        val view = windowView ?: return
        val params = windowParams ?: return
        val safe = safeDisplayBounds()
        // LayoutParams 的 x/y 以系统给 overlay 的 parent frame 为原点（已扣状态栏/导航/挖孔）；
        // 位置计算使用该可用区域的局部坐标，避免把 inset 再加一次。
        val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
        val density = appContext.resources.displayMetrics.density
        updateWidthLimit(view, available.width)
        val width = view.preferredWindowWidthPx()
        val state = settings.value
        val margin = (DEFAULT_BOTTOM_MARGIN_DP * density).roundToInt()
        val point = if (dragging) DesktopLyricsPoint(
            desktopLyricsLeftForCenter(available, width, dragCenterX),
            params.y.coerceIn(0, (available.height - view.reservedHeight).coerceAtLeast(0)),
        ) else desktopLyricsPoint(
            available = available,
            viewWidth = width,
            mainOnlyHeight = view.heightWithMainOnly,
            heightWithTranslation = view.reservedHeight,
            savedXFraction = state.desktopLyricsXFraction,
            savedYFraction = state.desktopLyricsYFraction,
            bottomMarginPx = margin,
        )
        // 键盘打开时临时抬到键盘上方；普通/恢复位置始终由保存的归一化坐标重算，不持久化临时位置。
        val targetY = desktopLyricsYWithIme(point.y, view.preferredHeight, imeTopLocalPx())
        if (params.x != point.x || params.y != targetY || params.width != width) {
            val desired = copyWindowParams(params).apply {
                x = point.x
                y = targetY
                this.width = width
            }
            if (updateWindowParams(view, desired, "position")) {
                windowParams = desired
            }
        }
        // 手指按住滑杆时让调色盘留在原地，避免窗口边缘夹取带着滑杆横移。
        if (previewWidthPercent == null) positionPaletteIfNeeded()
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.cutout?.let { cutout ->
                    left = maxOf(left, cutout.safeInsetLeft)
                    top = maxOf(top, cutout.safeInsetTop)
                    right = maxOf(right, cutout.safeInsetRight)
                    bottom = maxOf(bottom, cutout.safeInsetBottom)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                insets.displayCutout?.let { cutout ->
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

    private fun attachDrag(view: DesktopLyricsWindowView) {
        view.setOnTouchListener { _, event ->
            if (locked || windowView !== view) return@setOnTouchListener false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (imeBottomPx > 0) return@setOnTouchListener false
                dragCancelledByIme = false
                touchDown = true
            }
            if (dragCancelledByIme) {
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    dragCancelledByIme = false
                    touchDown = false
                }
                return@setOnTouchListener true
            }
            val params = windowParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    dragStartCenterX = params.x + params.width / 2f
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
                        // 超过触摸阈值才进入拖动；轻点只展开调色盘。
                        dragging = true
                        dragCenterX = dragStartCenterX
                        removePalette()
                        Diag.log(TAG, "drag start")
                    }
                    // x/y 是 parent frame 内的局部坐标，拖动增量仍用全局 raw 坐标。
                    val safe = safeDisplayBounds()
                    val minY = 0
                    val maxY = (safe.height - view.reservedHeight).coerceAtLeast(minY)
                    val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
                    dragCenterX = (dragStartCenterX + event.rawX - dragDownRawX)
                        .coerceIn(0f, safe.width.toFloat())
                    val x = desktopLyricsLeftForCenter(available, params.width, dragCenterX)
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
                    touchDown = false
                    if (dragging) {
                        Diag.log(TAG, "drag end")
                        // 保持 dragging=true 直到位置落库，避免异步写入前被旧设置吸回默认位置。
                        persistPosition(view, windowParams ?: params) { dragging = false }
                    } else {
                        togglePalette()
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    touchDown = false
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
        view: DesktopLyricsWindowView,
        params: WindowManager.LayoutParams,
        onFinished: () -> Unit,
    ) {
        if (windowView !== view) {
            onFinished()
            return
        }
        if (imeBottomPx > 0) {
            // 键盘期间的临时位置不写入用户位置。
            Diag.log(TAG, "position not persisted while ime visible")
            onFinished()
            return
        }
        val safe = safeDisplayBounds()
        val rangeY = (safe.height - view.reservedHeight).coerceAtLeast(0)
        val xFraction = (params.x + params.width / 2f) / safe.width.coerceAtLeast(1)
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
                positionWindowIfNeeded()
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

    private fun refreshAppearance() {
        val view = windowView ?: return
        val appearance = appearancePreferences.appearance.value
        view.updateAppearance(appearance)
        paletteView?.render(appearance)
        positionWindowIfNeeded()
        refreshScroll()
    }

    private fun updateWidthLimit(view: DesktopLyricsWindowView, availableWidth: Int) {
        val preview = previewWidthPercent
        val percent = preview ?: appearancePreferences.appearance.value.widthPercent
        view.setWindowWidth((availableWidth * (percent / 100f)).roundToInt(), showGuide = preview != null)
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
            gravity = Gravity.TOP or Gravity.LEFT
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

    private var dragStartCenterX = 0f
    private var dragCenterX = 0f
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
        const val IME_POLL_INTERVAL_MS = 150L
        const val DEFAULT_BOTTOM_MARGIN_DP = 240f
        const val PALETTE_GAP_DP = 4f
        const val DEFAULT_LAST_LINE_MS = 4_000L
    }
}
