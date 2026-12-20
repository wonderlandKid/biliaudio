package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager

/** 桌面歌词窗口的显示区域、系统 inset 与布局参数计算；不持有 View，也不驱动显隐。 */
internal class DesktopLyricsWindowGeometry(private val appContext: Context) {
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val inputManager = appContext.getSystemService(InputManager::class.java)
    fun createWindowContext(): Context? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return appContext
        val display: Display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        return appContext.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }

    fun displaySize(windowManager: WindowManager?): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager?.currentWindowMetrics?.bounds?.let { return it.width() to it.height() }
        }
        val metrics = appContext.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    @Suppress("DEPRECATION")
    fun safeDisplayBounds(windowManager: WindowManager?, windowView: DesktopLyricsWindowView?): DesktopLyricsBounds {
        val size = displaySize(windowManager)
        val full = DesktopLyricsBounds(0, 0, size.first, size.second)
        val insets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // overlay 的 rootWindowInsets 在 parent frame 内常为 0；用 WindowMetrics 的系统栏 inset。
            windowManager?.currentWindowMetrics?.windowInsets ?: windowView?.rootWindowInsets
        } else {
            windowView?.rootWindowInsets
        } ?: return full
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            return safeBounds(full, bars.left, bars.top, bars.right, bars.bottom)
        }
        var left = insets.systemWindowInsetLeft
        var top = insets.systemWindowInsetTop
        var right = insets.systemWindowInsetRight
        var bottom = insets.systemWindowInsetBottom
        fun merge(insetLeft: Int, insetTop: Int, insetRight: Int, insetBottom: Int) {
            left = maxOf(left, insetLeft)
            top = maxOf(top, insetTop)
            right = maxOf(right, insetRight)
            bottom = maxOf(bottom, insetBottom)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.cutout?.let {
                merge(it.safeInsetLeft, it.safeInsetTop, it.safeInsetRight, it.safeInsetBottom)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            insets.displayCutout?.let {
                merge(it.safeInsetLeft, it.safeInsetTop, it.safeInsetRight, it.safeInsetBottom)
            }
        }
        return safeBounds(full, left, top, right, bottom)
    }

    fun imeBottomPx(windowManager: WindowManager?): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        return windowManager?.currentWindowMetrics?.windowInsets
            ?.getInsets(WindowInsets.Type.ime())?.bottom?.coerceAtLeast(0) ?: 0
    }

    fun imeTopLocalPx(imeBottomPx: Int, windowManager: WindowManager?, windowView: DesktopLyricsWindowView?): Int? {
        if (imeBottomPx <= 0) return null
        val safe = safeDisplayBounds(windowManager, windowView)
        val keyboardTop = (displaySize(windowManager).second - imeBottomPx).coerceAtLeast(0)
        return (keyboardTop - safe.top).coerceAtLeast(0)
    }

    private fun safeBounds(full: DesktopLyricsBounds, left: Int, top: Int, right: Int, bottom: Int): DesktopLyricsBounds {
        val safe = DesktopLyricsBounds(
            full.left + left.coerceAtLeast(0),
            full.top + top.coerceAtLeast(0),
            full.right - right.coerceAtLeast(0),
            full.bottom - bottom.coerceAtLeast(0),
        )
        return if (safe.width > 0 && safe.height > 0) safe else full
    }

    fun overlayFlags(locked: Boolean): Int =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0

    fun copyWindowParams(source: WindowManager.LayoutParams) =
        WindowManager.LayoutParams().apply { copyFrom(source) }

    fun createLayoutParams(lockedAtAdd: Boolean, title: String = "DesktopLyrics"): WindowManager.LayoutParams =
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

    /** API31+ 每次锁定/首次添加都取输入框架实时阈值；低版本返回 1。 */
    fun resolveMaxObscuringOpacity(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 1f
        val threshold = runCatching { inputManager?.maximumObscuringOpacityForTouch }.getOrNull() ?: 1f
        return threshold.takeIf { it.isFinite() && it in 0f..1f } ?: 1f
    }

    fun lockedAlphaNow(): Float = lockedAlphaForThreshold(resolveMaxObscuringOpacity())
}
