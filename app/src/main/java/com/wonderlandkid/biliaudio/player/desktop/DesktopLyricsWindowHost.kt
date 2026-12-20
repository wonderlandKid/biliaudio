package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.media3.common.Player
import com.wonderlandkid.biliaudio.data.lyrics.LyricsTimeline
import com.wonderlandkid.biliaudio.data.model.AppSettings
import com.wonderlandkid.biliaudio.data.repository.SettingsRepository
import com.wonderlandkid.biliaudio.player.PlaybackController
import com.wonderlandkid.biliaudio.player.lyrics.CurrentLyricsSession
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 桌面歌词系统窗口宿主：单实例正文窗口、调色盘、IME 避让、位置更新与触摸接线。
 * 显示条件与生命周期监听由 [DesktopLyricsController] 驱动。
 */
internal class DesktopLyricsWindowHost(
    private val appContext: Context,
    private val player: Player,
    private val playbackController: PlaybackController,
    private val lyricsSession: CurrentLyricsSession,
    private val settingsRepository: SettingsRepository,
    private val appearancePreferences: DesktopLyricsAppearancePreferences,
    private val scope: CoroutineScope,
    private val isStarted: () -> Boolean,
    private val touchSlop: () -> Int,
    private val onOverlayPermissionDenied: () -> Unit,
) {
    private val settings: StateFlow<AppSettings> = settingsRepository.settings
    internal val geometry = DesktopLyricsWindowGeometry(appContext)
    var locked = false
    private var windowContext: Context? = null
    private var windowManager: WindowManager? = null
    private var windowView: DesktopLyricsWindowView? = null
    internal var windowParams: WindowManager.LayoutParams? = null
        private set
    private var windowLine: DesktopLine? = null
    private var paletteView: DesktopLyricsPaletteView? = null
    private var paletteParams: WindowManager.LayoutParams? = null
    private var scrollFramePending = false
    private val scrollFrame = Runnable {
        scrollFramePending = false
        refreshScroll()
    }
    private var previewWidthPercent: Int? = null
    private var addFailedUntilMs = 0L
    private var touch: DesktopLyricsTouchHandler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    /** 输入法可见高度（display 坐标，0 = 未显示）；用于临时把词窗抬到键盘上方。 */
    private var imeBottomPx = 0
    private val imePollRunnable = object : Runnable {
        override fun run() {
            if (!isStarted() || windowView == null) return
            if (refreshImeInset()) positionIfNeeded()
            mainHandler.postDelayed(this, IME_POLL_INTERVAL_MS)
        }
    }
    val isShowing: Boolean get() = windowView != null
    val windowTrackId: Long? get() = windowLine?.trackId
    val dragging: Boolean get() = touch?.dragging == true
    val imeVisible: Boolean get() = imeBottomPx > 0
    fun isCurrentView(view: DesktopLyricsWindowView): Boolean = windowView === view

    fun showOrUpdate(line: DesktopLine, timeMs: Long) {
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
                positionIfNeeded()
                if (wasBilingual != existing.hasTranslation) {
                    Diag.log(TAG, "window bilingual=${existing.hasTranslation} track=${line.trackId}")
                }
                refreshScroll(timeMs)
            } else {
                refreshScroll()
            }
            return
        }
        addWindow(line, timeMs, now)
    }

    fun removeWindow(reason: String) {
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
        touch = null
        runCatching { windowManager?.removeView(view) }.onFailure {
            Diag.log(TAG, "window remove failed reason=$reason", it)
        }
        Diag.log(TAG, "window hide reason=$reason")
    }

    fun applyLockState() {
        val view = windowView ?: return
        val params = windowParams ?: return
        if (locked) removePalette()
        val flags = geometry.overlayFlags(locked)
        val alpha = if (locked) geometry.lockedAlphaNow() else 1f
        if (params.flags == flags && params.alpha == alpha) return
        val desired = geometry.copyWindowParams(params).apply {
            this.flags = flags
            this.alpha = alpha
        }
        if (updateWindowParams(view, desired, "lock state")) {
            windowParams = desired
            Diag.log(TAG, "window locked=$locked alpha=$alpha")
        }
    }

    fun refreshAppearance() {
        val view = windowView ?: return
        val appearance = appearancePreferences.appearance.value
        view.updateAppearance(appearance)
        paletteView?.render(appearance)
        positionIfNeeded()
        refreshScroll()
    }

    fun tearDown(reason: String) {
        removeWindow(reason)
        windowContext = null
        windowManager = null
    }

    internal fun safeDisplayBounds(): DesktopLyricsBounds =
        geometry.safeDisplayBounds(windowManager, windowView)
    internal fun dragWindow(
        view: DesktopLyricsWindowView, params: WindowManager.LayoutParams,
        move: DesktopTouchMove, safe: DesktopLyricsBounds,
    ) {
        val maxY = (safe.height - view.reservedHeight).coerceAtLeast(0)
        val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
        val x = desktopLyricsLeftForCenter(available, params.width, move.centerX)
        val y = move.rawTargetY.coerceIn(0, maxY)
        if (params.x == x && params.y == y) return
        val desired = geometry.copyWindowParams(params).apply {
            this.x = x
            this.y = y
        }
        if (!updateWindowParams(view, desired, "drag")) return
        windowParams = desired
    }

    internal fun persistPosition(
        view: DesktopLyricsWindowView, params: WindowManager.LayoutParams, onFinished: () -> Unit,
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
                        xFraction.coerceIn(0f, 1f), yFraction.coerceIn(0f, 1f),
                    )
                }.onFailure { Diag.log(TAG, "persist window position failed", it) }
            } finally {
                // 拖动结束不重算锁定 flags/alpha，保持既有窗口更新时序。
                onFinished()
                positionIfNeeded()
            }
        }
    }

    private fun addWindow(line: DesktopLine, timeMs: Long, now: Long) {
        // 添加前再读一次实际授权；系统撤权时已有窗口由 AppOps/系统回收兜底。
        if (!Settings.canDrawOverlays(appContext)) {
            onOverlayPermissionDenied()
            removeWindow(reason = "permission denied")
            return
        }
        try {
            val context = windowContext ?: geometry.createWindowContext()?.also { windowContext = it }
            val wm = windowManager
                ?: context?.getSystemService(WindowManager::class.java)?.also { windowManager = it }
            checkNotNull(context) { "window context unavailable" }
            checkNotNull(wm) { "window manager unavailable" }
            val view = DesktopLyricsWindowView(context, appearancePreferences.appearance.value).apply {
                render(line.content, line.item, line.endMs, timeMs)
                updateWidthLimit(this, safeDisplayBounds().width)
            }
            val params = geometry.createLayoutParams(locked).apply { width = view.preferredWindowWidthPx() }
            view.alpha = 0f
            wm.addView(view, params)
            windowView = view
            windowParams = params
            windowLine = line
            touch = DesktopLyricsTouchHandler(this, view, touchSlop()).also { it.attach() }
            refreshImeInset()
            startImePolling()
            view.setOnApplyWindowInsetsListener { _, insets ->
                positionIfNeeded()
                insets
            }
            view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                positionIfNeeded()
                refreshScroll()
            }
            view.requestApplyInsets()
            view.post {
                if (windowView === view) {
                    positionIfNeeded()
                    view.alpha = 1f
                    // post() 可能早于首次 layout；下一帧再按真实宽高定位。
                    view.postOnAnimation {
                        if (windowView === view && !dragging) positionIfNeeded()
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

    /** 键盘在 overlay 收不到常规 inset 分发，低频轮询并在变化时重算位置；手势中途出现则取消整段序列。 */
    private fun refreshImeInset(): Boolean {
        val bottom = geometry.imeBottomPx(windowManager)
        if (bottom == imeBottomPx) return false
        imeBottomPx = bottom
        Diag.log(TAG, "ime inset bottom=$bottom")
        if (bottom > 0) {
            touch?.cancelForIme()?.let { wasDragging ->
                Diag.log(TAG, if (wasDragging) "drag cancelled by ime" else "press cancelled by ime")
            }
            removePalette()
        }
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
    private fun imeTopLocalPx(): Int? = geometry.imeTopLocalPx(imeBottomPx, windowManager, windowView)
    internal fun togglePalette() {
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
                if (canPreviewWidth()) {
                    previewWidthPercent = percent
                    positionIfNeeded()
                }
            },
            onWidthSelected = { percent ->
                if (canPreviewWidth()) {
                    previewWidthPercent = null
                    if (percent != appearancePreferences.appearance.value.widthPercent) {
                        appearancePreferences.setWidthPercent(percent)
                        Diag.log(TAG, "window width saved percent=$percent")
                    }
                    positionIfNeeded()
                }
            },
        )
        view.render(appearancePreferences.appearance.value)
        val params = paletteLayout(view, geometry.createLayoutParams(false, "DesktopLyricsPalette")) ?: return
        runCatching { wm.addView(view, params) }
            .onSuccess {
                paletteView = view
                paletteParams = params
                Diag.log(TAG, "palette expanded")
            }
            .onFailure { Diag.log(TAG, "palette add failed", it) }
    }

    private fun canPreviewWidth(): Boolean = paletteView != null && imeBottomPx == 0 && !locked
    private fun paletteLayout(palette: DesktopLyricsPaletteView, params: WindowManager.LayoutParams): WindowManager.LayoutParams? {
        val lyrics = windowView ?: return null
        val lyricsParams = windowParams ?: return null
        val safe = safeDisplayBounds()
        val imeTop = imeTopLocalPx()
        val availableBottom = if (imeTop != null) minOf(safe.height, imeTop) else safe.height
        val available = DesktopLyricsBounds(0, 0, safe.width, availableBottom)
        palette.adaptToWidth(available.width)
        palette.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val lyricsBounds = DesktopLyricsBounds(
            lyricsParams.x, lyricsParams.y,
            lyricsParams.x + lyricsParams.width, lyricsParams.y + lyrics.preferredHeight,
        )
        val gap = (PALETTE_GAP_DP * appContext.resources.displayMetrics.density).roundToInt()
        val point = desktopLyricsPalettePoint(
            available, lyricsBounds, palette.measuredWidth, palette.measuredHeight, gap,
        ) ?: return null
        return geometry.copyWindowParams(params).apply {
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

    internal fun removePalette() {
        val view = paletteView ?: return
        paletteView = null
        paletteParams = null
        val wasPreviewingWidth = previewWidthPercent != null
        previewWidthPercent = null
        runCatching { windowManager?.removeView(view) }
            .onFailure { Diag.log(TAG, "palette remove failed", it) }
        Diag.log(TAG, "palette collapsed")
        if (wasPreviewingWidth) positionIfNeeded()
    }

    internal fun positionIfNeeded() {
        val view = windowView ?: return
        val params = windowParams ?: return
        val safe = safeDisplayBounds()
        // LayoutParams 的 x/y 以 overlay 的 parent frame 为原点（已扣系统栏）；这里用局部坐标。
        val available = DesktopLyricsBounds(0, 0, safe.width, safe.height)
        val margin = (DEFAULT_BOTTOM_MARGIN_DP * appContext.resources.displayMetrics.density).roundToInt()
        updateWidthLimit(view, available.width)
        val width = view.preferredWindowWidthPx()
        val state = settings.value
        val point = if (dragging) DesktopLyricsPoint(
            desktopLyricsLeftForCenter(available, width, touch?.centerX ?: 0f),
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
        // 键盘打开时临时抬到键盘上方；恢复位置始终由保存的归一化坐标重算，不持久化临时位置。
        val targetY = desktopLyricsYWithIme(point.y, view.preferredHeight, imeTopLocalPx())
        if (params.x != point.x || params.y != targetY || params.width != width) {
            val desired = geometry.copyWindowParams(params).apply {
                x = point.x
                y = targetY
                this.width = width
            }
            if (updateWindowParams(view, desired, "position")) windowParams = desired
        }
        // 手指按住滑杆时让调色盘留在原地，避免窗口边缘夹取带着滑杆横移。
        if (previewWidthPercent == null) positionPaletteIfNeeded()
    }

    private fun updateWindowParams(view: View, desired: WindowManager.LayoutParams, reason: String): Boolean {
        if (windowView !== view) return false
        val wm = windowManager ?: return false
        return runCatching { wm.updateViewLayout(view, desired) }
            .onFailure { error ->
                addFailedUntilMs = SystemClock.elapsedRealtime() + ADD_FAIL_BACKOFF_MS
                Diag.log(TAG, "window update FAILED reason=$reason ${error.javaClass.simpleName}: ${error.message}", error)
                if (windowView === view) removeWindow(reason = "window update failed: $reason")
            }
            .isSuccess
    }

    private fun updateWidthLimit(view: DesktopLyricsWindowView, availableWidth: Int) {
        val preview = previewWidthPercent
        val percent = preview ?: appearancePreferences.appearance.value.widthPercent
        view.setWindowWidth((availableWidth * (percent / 100f)).roundToInt(), showGuide = preview != null)
    }

    private companion object {
        const val TAG = "DesktopLyrics"
        const val ADD_FAIL_BACKOFF_MS = 5_000L
        const val IME_POLL_INTERVAL_MS = 150L
        const val DEFAULT_BOTTOM_MARGIN_DP = 240f
        const val PALETTE_GAP_DP = 4f
    }
}
