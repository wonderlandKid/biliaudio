package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.wonderlandkid.biliaudio.data.model.LyricItem
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 调色盘独立布局，显隐不参与正文测量。 */
internal class DesktopLyricsWindowView(
    context: Context,
    appearance: DesktopLyricsAppearance,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val mask = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(0x66000000)
    }
    private var lineWidthLimitPx = resources.displayMetrics.widthPixels
    private val mainView = DesktopLyricsLineView(context)
    private val translationView = DesktopLyricsLineView(context).apply {
        visibility = View.GONE
    }

    val hasTranslation: Boolean get() = translationView.visibility == View.VISIBLE

    /** 仅测试用：主行当前横向滚动比例，用于验证切行首帧不继承上一行。 */
    internal fun mainScrollFractionForTest(): Float = mainView.scrollFractionForTest()

    /** 仅测试用：主行切行后的重绘请求次数，用于验证同文异时行也会刷新画面。 */
    internal fun mainRedrawCountForTest(): Int = mainView.redrawCountForTest()

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = mask
        addView(mainView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(
            translationView,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            },
        )
        updateAppearance(appearance)
    }

    fun render(content: DesktopLyricsContent, item: LyricItem, endMs: Long, timeMs: Long) {
        val wordLine = item as? LyricItem.WordsLyric
        mainView.setLine(content.main, item.time, endMs, wordLine?.words.orEmpty(), timeMs)
        val translation = content.translation
        if (translation != null) {
            val translatedWords = wordLine?.let {
                (it.translationVariants + it.translation).firstOrNull { variant ->
                    variant.content.trim() == translation && variant.words.isNotEmpty()
                }?.words
            }.orEmpty()
            translationView.setLine(translation, item.time, endMs, translatedWords, timeMs)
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

    fun updateAppearance(appearance: DesktopLyricsAppearance) {
        val size = appearance.sizeSp.toFloat()
        val color = appearance.color.argb
        mainView.updateStyle(spToPx(size), color)
        translationView.updateStyle(spToPx(size * 0.82f), (color and 0x00FFFFFF) or 0xE6000000.toInt())
        // 背景透明度变化时保留正文的测量边距。
        mask.alpha = if (appearance.backgroundEnabled) 255 else 0
    }

    private fun spToPx(sp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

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

private class DesktopLyricsLineView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(5f * density, 0f, 2f * density, 0xCC000000.toInt())
    }
    private var text = ""
    private var textLayout = buildTextLayout()
    private var startMs = 0L
    private var endMs = 0L
    private var words = emptyList<LyricItem.WordsLyric.WordWithTiming>()
    private var scroll = DesktopLyricsScroll(0L, 0L, emptyList())
    private var fraction = 0f
    private var lastTimeMs = 0L
    private var redrawCount = 0

    val textWidth: Int get() = textLayout.width

    fun scrollFractionForTest(): Float = fraction

    fun redrawCountForTest(): Int = redrawCount

    fun setLine(
        text: String,
        startMs: Long,
        endMs: Long,
        words: List<LyricItem.WordsLyric.WordWithTiming>,
        timeMs: Long,
    ) {
        this.startMs = startMs
        this.endMs = endMs
        this.words = words
        val singleLine = text.replace('\n', ' ').replace('\r', ' ')
        if (this.text != singleLine) {
            this.text = singleLine
            updateLayout()
        }
        lastTimeMs = timeMs
        scroll = buildScrollTimeline()
        // 切行首帧就落到新行自己的横向位置，不沿用上一行残留的 fraction。
        fraction = scroll.fractionAt(timeMs)
        // 同文异时的下一句尺寸不变时 updateWindowWidth/updateScroll 可能都不触发重绘，显式刷新一帧。
        redrawCount++
        invalidate()
    }

    fun updateStyle(sizePx: Float, color: Int) {
        if (paint.color != color) {
            paint.color = color
            invalidate()
        }
        if (paint.textSize == sizePx) return
        paint.textSize = sizePx
        updateLayout()
        scroll = buildScrollTimeline()
        fraction = scroll.fractionAt(lastTimeMs)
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
