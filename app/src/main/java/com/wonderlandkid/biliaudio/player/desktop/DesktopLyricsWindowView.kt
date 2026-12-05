package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.wonderlandkid.biliaudio.data.model.LyricItem
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 桌面歌词正文窗口。操作按钮单独布局，显隐不参与正文测量。 */
internal class DesktopLyricsWindowView(context: Context) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private var fontScale = resources.configuration.fontScale
    private var lineWidthLimitPx = resources.displayMetrics.widthPixels
    private val mainView = DesktopLyricsLineView(context, 18f, Color.WHITE)
    private val translationView = DesktopLyricsLineView(context, 15f, 0xE6FFFFFF.toInt()).apply {
        visibility = View.GONE
    }

    val hasTranslation: Boolean get() = translationView.visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = roundedBackground(14 * density, 0x66000000)
        addView(mainView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(
            translationView,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            },
        )
    }

    fun render(content: DesktopLyricsContent, item: LyricItem, endMs: Long) {
        val wordLine = item as? LyricItem.WordsLyric
        mainView.setLine(content.main, item.time, endMs, wordLine?.words.orEmpty())
        val translation = content.translation
        if (translation != null) {
            val translatedWords = wordLine?.let {
                (it.translationVariants + it.translation).firstOrNull { variant ->
                    variant.content.trim() == translation && variant.words.isNotEmpty()
                }?.words
            }.orEmpty()
            translationView.setLine(translation, item.time, endMs, translatedWords)
        }
        translationView.visibility = if (translation != null) View.VISIBLE else View.GONE
        contentDescription = if (translation == null) {
            "桌面歌词：${content.main}"
        } else {
            "桌面歌词：${content.main}，译文：$translation"
        }
    }

    fun updateScroll(timeMs: Long): Boolean {
        val mainMoving = mainView.updateScroll(timeMs)
        val translationMoving = hasTranslation && translationView.updateScroll(timeMs)
        return mainMoving || translationMoving
    }

    fun updateTextMetrics(fontScale: Float) {
        if (this.fontScale == fontScale) return
        this.fontScale = fontScale
        mainView.updateTextMetrics(fontScale)
        translationView.updateTextMetrics(fontScale)
    }

    fun setLineWidthLimit(limitPx: Int) {
        lineWidthLimitPx = limitPx.coerceAtLeast(1)
    }

    // 首次 addView 前确定宽度，避免系统窗口按过窄的临时约束测量。
    fun preferredWindowWidthPx(): Int {
        val translationWidth = if (hasTranslation) translationView.textWidth else 0
        return maxOf(mainView.textWidth, translationWidth)
            .coerceIn(1, lineWidthLimitPx) + paddingLeft + paddingRight
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}

private class DesktopLyricsLineView(
    context: Context,
    private val sizeSp: Float,
    color: Int,
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = sizeSp * density * resources.configuration.fontScale
        setShadowLayer(5f * density, 0f, 2f * density, 0xCC000000.toInt())
    }
    private var text = ""
    private var textLayout = buildTextLayout()
    private var startMs = 0L
    private var endMs = 0L
    private var words = emptyList<LyricItem.WordsLyric.WordWithTiming>()
    private var scroll = DesktopLyricsScroll(0L, 0L, emptyList())
    private var fraction = 0f

    val textWidth: Int get() = textLayout.width

    fun setLine(
        text: String,
        startMs: Long,
        endMs: Long,
        words: List<LyricItem.WordsLyric.WordWithTiming>,
    ) {
        this.startMs = startMs
        this.endMs = endMs
        this.words = words
        val singleLine = text.replace('\n', ' ').replace('\r', ' ')
        if (this.text != singleLine) {
            this.text = singleLine
            updateLayout()
        }
        scroll = buildScrollTimeline()
    }

    fun updateTextMetrics(fontScale: Float) {
        paint.textSize = sizeSp * density * fontScale
        updateLayout()
        scroll = buildScrollTimeline()
    }

    fun updateScroll(timeMs: Long): Boolean {
        if (width <= 0 || textWidth <= width) return false
        val next = scroll.fractionAt(timeMs)
        if (next != fraction) {
            fraction = next
            invalidate()
        }
        return timeMs < scroll.endMs
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(textWidth, widthMeasureSpec),
            resolveSize(textLayout.height, heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val overflow = (textWidth - width).coerceAtLeast(0)
        val reveal = if (textLayout.getParagraphDirection(0) < 0) 1f - fraction else fraction
        canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.translate(-overflow * reveal, 0f)
        textLayout.draw(canvas)
        canvas.restore()
    }

    private fun updateLayout() {
        textLayout = buildTextLayout()
        requestLayout()
        invalidate()
    }

    private fun buildTextLayout(): StaticLayout {
        val width = ceil(Layout.getDesiredWidth(text, paint)).toInt().coerceAtLeast(1)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setMaxLines(1)
            .build()
    }

    private fun buildScrollTimeline(): DesktopLyricsScroll {
        var cursor = 0
        var previousTime = startMs
        var previousFraction = 0f
        val rtl = textLayout.getParagraphDirection(0) < 0
        val cues = words.mapNotNull { word ->
            val token = word.content.trim()
            if (token.isEmpty()) return@mapNotNull null
            val start = text.indexOf(token, startIndex = cursor)
            if (start < 0) return@mapNotNull null
            cursor = start + token.length
            val x = textLayout.getPrimaryHorizontal(cursor)
            val reveal = if (rtl) textWidth - x else x
            val fraction = (reveal / textWidth).coerceIn(previousFraction, 1f)
            val cueStart = maxOf(word.startTime, previousTime)
            val cueEnd = minOf(word.endTime, endMs)
            if (cueEnd <= cueStart || fraction <= previousFraction) return@mapNotNull null
            previousTime = cueEnd
            previousFraction = fraction
            DesktopLyricsScrollWord(cueStart, cueEnd, fraction)
        }
        return DesktopLyricsScroll(startMs, endMs, cues)
    }
}

internal class DesktopLyricsActionsView(
    context: Context,
    onClose: () -> Unit,
    onLock: () -> Unit,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val closeAction = createAction("关闭", onClose)
    private val lockAction = createAction("锁定", onLock)

    init {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(4), dp(8), dp(4))
        background = roundedBackground(dp(14).toFloat(), 0x66000000)
        addView(closeAction)
        addView(
            lockAction,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            },
        )
        updateTextMetrics(resources.configuration.fontScale)
    }

    fun updateTextMetrics(fontScale: Float) {
        val size = 14f * density * fontScale
        closeAction.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        lockAction.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
    }

    private fun createAction(label: String, action: () -> Unit): TextView = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        background = roundedBackground(dp(10).toFloat(), 0x33FFFFFF)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}

private fun roundedBackground(radius: Float, color: Int) = GradientDrawable().apply {
    cornerRadius = radius
    setColor(color)
}
