package com.wonderlandkid.biliaudio.ui.layers

import androidx.compose.ui.geometry.Rect

/** 共享元素 rect 的线性插值；封面与曲名共用。 */
internal fun lerpRect(a: Rect, b: Rect, t: Float): Rect = Rect(
    left = a.left + (b.left - a.left) * t,
    top = a.top + (b.top - a.top) * t,
    right = a.right + (b.right - a.right) * t,
    bottom = a.bottom + (b.bottom - a.bottom) * t,
)
