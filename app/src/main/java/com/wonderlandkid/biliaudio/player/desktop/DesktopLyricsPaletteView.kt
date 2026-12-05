package com.wonderlandkid.biliaudio.player.desktop

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** 系统悬浮窗里的颜色与字号控件，独立测量以固定歌词正文的锚点。 */
internal class DesktopLyricsPaletteView(
    context: Context,
    onColorSelected: (DesktopLyricsColor) -> Unit,
    onSizeDelta: (Int) -> Unit,
) : LinearLayout(context) {
    private val step = DesktopLyricsAppearance.SIZE_STEP_SP
    private val colors = DesktopLyricsColor.entries.associateWith { color ->
        ImageButton(context).apply {
            val inset = dp(10)
            setPadding(inset, inset, inset, inset)
            background = buttonRipple()
            contentDescription = "${color.label}歌词"
            setOnClickListener { onColorSelected(color) }
        }
    }
    private val decrease = sizeButton("−", "缩小歌词字号") { onSizeDelta(-step) }
    private val increase = sizeButton("+", "放大歌词字号") { onSizeDelta(step) }

    init {
        gravity = Gravity.CENTER
        val padding = dp(PADDING_DP)
        setPadding(padding, dp(4), padding, dp(4))
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(0xEFF8F6FC.toInt())
        }
        addView(buttonGroup(colors.values))
        addView(buttonGroup(listOf(decrease, increase)))
    }

    fun adaptToWidth(availableWidth: Int) {
        val rowWidth = dp(BUTTON_DP) * (colors.size + 2) + paddingLeft + paddingRight
        orientation = if (rowWidth <= availableWidth) HORIZONTAL else VERTICAL
    }

    fun render(appearance: DesktopLyricsAppearance) {
        for ((color, button) in colors) {
            button.isSelected = color == appearance.color
            button.setImageDrawable(circle(color.argb).apply {
                if (button.isSelected) setStroke(dp(2), INK)
                else setStroke(dp(1), 0x33000000)
            })
        }
        decrease.isEnabled = appearance.canDecreaseSize
        increase.isEnabled = appearance.canIncreaseSize
        decrease.alpha = if (decrease.isEnabled) 1f else 0.32f
        increase.alpha = if (increase.isEnabled) 1f else 0.32f
    }

    private fun buttonGroup(buttons: Collection<View>) = LinearLayout(context).apply {
        val target = dp(BUTTON_DP)
        for (button in buttons) {
            addView(button, LayoutParams(target, target))
        }
    }

    private fun sizeButton(symbol: String, label: String, action: () -> Unit) = TextView(context).apply {
        text = symbol
        textSize = 23f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(INK)
        gravity = Gravity.CENTER
        background = buttonRipple()
        contentDescription = label
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun buttonRipple() = RippleDrawable(
        ColorStateList.valueOf(0x24000000),
        null,
        circle(Color.WHITE),
    )

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val BUTTON_DP = 48
        const val PADDING_DP = 6
        const val INK = 0xFF292732.toInt()
    }
}
