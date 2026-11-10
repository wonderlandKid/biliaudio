package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 统一封面加载组件（v0.29.0 起委托给 [AlbumArtwork]：投影 + 细高光边 + 克制圆角）。
 */
@Composable
fun CoverImage(
    url: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp,
    contentScale: ContentScale = ContentScale.Crop,
) {
    AlbumArtwork(
        url = url,
        modifier = modifier,
        cornerRadius = cornerRadius,
        contentScale = contentScale,
    )
}

/**
 * 柔光渐变背景（保留给少数需要局部光晕的容器；页面级氛围请用 [AmbientBackdrop]）。
 */
@Composable
fun CoverGlowBackground(
    modifier: Modifier = Modifier,
    topColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    bottomColor: Color = MaterialTheme.colorScheme.surface,
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(topColor, bottomColor)),
        ),
    )
}
