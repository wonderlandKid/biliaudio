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
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import kotlin.math.roundToInt

/** 悬浮调色盘独立测量，展开时不会改变歌词位置。 */
internal class DesktopLyricsPaletteView(
    context: Context,
    onColorSelected: (DesktopLyricsColor) -> Unit,
    onSizeDelta: (Int) -> Unit,
    onWidthPreview: (Int) -> Unit,
    onWidthSelected: (Int) -> Unit,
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
    private val controls = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        addView(buttonGroup(colors.values))
        addView(buttonGroup(listOf(decrease, increase)))
    }
    private var trackingWidth = false
    private val widthLabel = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 13f
        setTextColor(INK)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val widthSlider = SeekBar(context).apply {
        max = DesktopLyricsAppearance.MAX_WIDTH_PERCENT - DesktopLyricsAppearance.MIN_WIDTH_PERCENT
        contentDescription = "歌词宽度"
        thumbTintList = ColorStateList.valueOf(INK)
        progressTintList = ColorStateList.valueOf(INK)
        progressBackgroundTintList = ColorStateList.valueOf(0x33000000)
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        val padding = dp(PADDING_DP)
        setPadding(padding, dp(4), padding, dp(4))
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(0xEFF8F6FC.toInt())
        }
        addView(controls)
        addView(widthLabel)
        addView(widthSlider, LayoutParams(LayoutParams.MATCH_PARENT, dp(BUTTON_DP)))
        widthSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val percent = progress + DesktopLyricsAppearance.MIN_WIDTH_PERCENT
                showWidthPercent(percent)
                if (fromUser) {
                    if (trackingWidth) onWidthPreview(percent) else onWidthSelected(percent)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                trackingWidth = true
                onWidthPreview(seekBar.progress + DesktopLyricsAppearance.MIN_WIDTH_PERCENT)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                trackingWidth = false
                onWidthSelected(seekBar.progress + DesktopLyricsAppearance.MIN_WIDTH_PERCENT)
            }
        })
    }

    fun adaptToWidth(availableWidth: Int) {
        val rowWidth = dp(BUTTON_DP) * (colors.size + 2) + paddingLeft + paddingRight
        controls.orientation = if (rowWidth <= availableWidth) HORIZONTAL else VERTICAL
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
        if (!trackingWidth) {
            widthSlider.progress = appearance.widthPercent - DesktopLyricsAppearance.MIN_WIDTH_PERCENT
            showWidthPercent(appearance.widthPercent)
        }
    }

    private fun showWidthPercent(percent: Int) {
        widthLabel.text = "歌词宽度 $percent%"
        ViewCompat.setStateDescription(widthSlider, "$percent%")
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
