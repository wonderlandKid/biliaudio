package com.wonderlandkid.biliaudio.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size

/**
 * 统一封面加载组件：自动圆角、占位底色、渐显。
 */
@Composable
fun CoverImage(
    /** 任意 Coil 可加载的数据：远程 URL、本地 [File] 路径或 content Uri */
    url: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    contentScale: ContentScale = ContentScale.Crop,
    /**
     * 固定解码尺寸（px，正方形）。共享封面 overlay 的容器尺寸会随拖动逐帧变化，
     * 若不固定，Coil 会按每帧尺寸反复请求/解码，过渡中容易停留在低清位图（封面发糊、像重影）。
     * 传 null 时沿用按实际布局尺寸请求（普通封面）。
     */
    requestSizePx: Int? = null,
    /**
     * 是否绘制占位底色。共享封面 overlay 必须关掉（v0.74.0）：
     * 首次组合时 Coil 还没交付位图，占位色会先画出来 —— 重装后缓存为空时，
     * 这个占位就是一帧"发白"，表现为上滑初期闪白。关闭后首帧透明，等位图直接出现。
     */
    showPlaceholder: Boolean = true,
) {
    val shape = RoundedCornerShape(cornerRadius)
    AsyncImage(
        model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
            .data(url)
            // 共享封面过渡要求 overlay 与真实封面逐帧一致；Coil 自带的 crossfade
            // 会在交接帧先淡出占位色，造成闪烁/发灰，所以封面统一不做交叉淡入。
            .crossfade(false)
            .apply {
                if (requestSizePx != null && requestSizePx > 0) {
                    size(Size(requestSizePx, requestSizePx))
                }
            }
            .build(),
        contentDescription = null,
        contentScale = contentScale,
        placeholder = ColorPainter(
            if (showPlaceholder) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        ),
        error = ColorPainter(
            if (showPlaceholder) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        ),
        modifier = modifier.clip(shape),
    )
}
