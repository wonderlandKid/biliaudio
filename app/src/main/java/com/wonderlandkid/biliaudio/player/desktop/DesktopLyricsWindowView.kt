package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil

/**
 * 桌面歌词窗口内容（主行 + 可选译文行）。
 *
 * 系统窗口始终是同一实例；译文出现/消失只切子 View 可见性，窗口高度变化由控制器的
 * layout 监听重新夹回安全区域。两行各自单行省略，避免长译文把主行挤出窗口。
 */
internal class DesktopLyricsWindowView(context: Context) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private var fontScale = resources.configuration.fontScale
    private var lineWidthLimitPx = resources.displayMetrics.widthPixels
    private val mainView = createLine(TEXT_SIZE_SP)
    private val translationView = createLine(TRANSLATION_SIZE_SP).apply {
        setTextColor(TRANSLATION_COLOR)
        visibility = View.GONE
    }
    private val actionsView = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        setPadding(0, dp(6), 0, 0)
    }
    private val closeAction = createAction("关闭")
    private val lockAction = createAction("锁定")
    var onCloseAction: (() -> Unit)? = null
    var onLockAction: (() -> Unit)? = null

    val hasTranslation: Boolean get() = translationView.visibility == View.VISIBLE
    val actionsExpanded: Boolean get() = actionsView.visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = 14 * density
            setColor(0x66000000)
        }
        addView(mainView)
        addView(
            translationView,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            },
        )
        actionsView.addView(closeAction)
        actionsView.addView(
            lockAction,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            },
        )
        addView(actionsView)
        closeAction.setOnClickListener { onCloseAction?.invoke() }
        lockAction.setOnClickListener { onLockAction?.invoke() }
    }

    fun setActionsExpanded(expanded: Boolean) {
        if (actionsView.visibility == if (expanded) View.VISIBLE else View.GONE) return
        actionsView.visibility = if (expanded) View.VISIBLE else View.GONE
        requestLayout()
    }

    /** 返回切换后的展开状态。 */
    fun toggleActions(): Boolean {
        val expanded = !actionsExpanded
        setActionsExpanded(expanded)
        return expanded
    }

    fun render(content: DesktopLyricsContent) {
        if (mainView.text.toString() != content.main) {
            mainView.text = content.main
        }
        val translation = content.translation
        if (translation == null) {
            if (translationView.visibility != View.GONE) translationView.visibility = View.GONE
        } else {
            if (translationView.text.toString() != translation) {
                translationView.text = translation
            }
            if (translationView.visibility != View.VISIBLE) translationView.visibility = View.VISIBLE
        }
        val description = if (translation == null) {
            "桌面歌词：${content.main}"
        } else {
            "桌面歌词：${content.main}，译文：$translation"
        }
        if (contentDescription?.toString() != description) {
            contentDescription = description
        }
    }

    /** 系统字体比例变化时只改字号；窗口实例和当前行都保持。 */
    fun updateTextMetrics(fontScale: Float) {
        if (this.fontScale == fontScale) return
        this.fontScale = fontScale
        mainView.setTextSize(TypedValue.COMPLEX_UNIT_PX, TEXT_SIZE_SP * density * fontScale)
        translationView.setTextSize(TypedValue.COMPLEX_UNIT_PX, TRANSLATION_SIZE_SP * density * fontScale)
    }

    /**
     * 主行、译文分别按同一安全宽度上限省略，长句不会撑出屏幕。
     * 上限不变时直接返回：TextView.setMaxWidth 会无条件 requestLayout，
     * 而本方法会被位置重算/布局监听反复调用，否则会形成每帧重新布局。
     */
    fun setLineWidthLimit(limitPx: Int) {
        val normalized = limitPx.coerceAtLeast(0)
        if (lineWidthLimitPx == normalized) return
        lineWidthLimitPx = normalized
        mainView.maxWidth = lineWidthLimitPx
        translationView.maxWidth = lineWidthLimitPx
    }

    /**
     * 显式窗口宽度：上屏第一帧前按实际文本量好，避免悬浮窗首帧拿到很小的 AT_MOST
     * 后长句被永久省略。宽度上限仍由 [setLineWidthLimit] 控制。
     */
    fun preferredWindowWidthPx(): Int {
        val content = maxOf(
            mainView.paint.measureText(mainView.text.toString()),
            if (translationView.visibility == View.VISIBLE) {
                translationView.paint.measureText(translationView.text.toString())
            } else {
                0f
            },
        )
        val horizontalPadding = paddingLeft + paddingRight
        val actionsWidth = if (actionsExpanded) ACTIONS_WIDTH_DP * density else 0f
        val desired = maxOf(ceil(content).toInt(), ceil(actionsWidth).toInt()) +
            horizontalPadding + dp(2)
        return desired.coerceAtMost(lineWidthLimitPx + horizontalPadding)
    }

    private fun createAction(label: String): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, ACTION_SIZE_SP * density * fontScale)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(5), dp(12), dp(5))
        background = GradientDrawable().apply {
            cornerRadius = 10 * density
            setColor(0x33FFFFFF)
        }
        isClickable = true
        isFocusable = true
        contentDescription = label
    }

    private fun createLine(sizeSp: Float): TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeSp * density * fontScale)
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setShadowLayer(5f * density, 0f, 2f * density, 0xCC000000.toInt())
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val TEXT_SIZE_SP = 18f
        const val TRANSLATION_SIZE_SP = 15f
        const val TRANSLATION_COLOR = 0xE6FFFFFF.toInt()
        const val ACTION_SIZE_SP = 14f
        const val ACTIONS_WIDTH_DP = 132f
    }
}
