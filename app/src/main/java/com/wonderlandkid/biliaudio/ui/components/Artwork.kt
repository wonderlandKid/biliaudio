package com.wonderlandkid.biliaudio.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawBehind
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.wonderlandkid.biliaudio.ui.theme.ArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.BiliElevation
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras

/**
 * 专辑封面（现代轻拟物版本）。
 *
 * - 真实投影（纸/板质感），不是卡片投影；
 * - 1px 渐变描边：上缘微高光、下缘微暗边，让封面「立起来」；
 * - 圆角克制（默认 6dp），像印刷品而不是 App 卡片。
 */
@Composable
fun AlbumArtwork(
    url: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp,
    elevation: Dp = BiliElevation.artwork,
    shape: RoundedCornerShape = RoundedCornerShape(cornerRadius),
    contentScale: ContentScale = ContentScale.Crop,
) {
    val extras = LocalBiliExtras.current
    AsyncImage(
        model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
            .data(url)
            .crossfade(true)
            .build(),
        contentDescription = null,
        contentScale = contentScale,
        placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHigh),
        error = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier
            .graphicsLayer {
                ambientShadowColor = extras.shadow
                spotShadowColor = extras.shadow
            }
            .shadow(elevation = elevation, shape = shape, clip = false)
            .clip(shape)
            .drawWithContent {
                drawContent()
                // 细渐变描边：上缘高光、下缘暗边
                val stroke = 1.dp.toPx()
                val gradient = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (extras.isDark) 0.16f else 0.55f),
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = if (extras.isDark) 0.30f else 0.14f),
                )
                drawRoundRect(
                    brush = gradient,
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cornerRadius.toPx()),
                    style = Stroke(width = stroke),
                )
            },
    )
}

/**
 * 黑胶唱片（现代轻拟物）：深色盘体 + 细沟槽 + 封面配色的中心标签。
 *
 * 只作为正在播放页的空间层次元素；播放时匀速旋转（物理上黑胶就是恒速转动，
 * 这里刻意使用 LinearEasing 而不是「动画曲线」，暂停时停在当前角度）。
 */
@Composable
fun VinylRecord(
    ambient: ArtworkAmbient,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            angle.animateTo(
                targetValue = angle.value + 360f,
                animationSpec = tween(durationMillis = 16_000, easing = LinearEasing),
            )
            // 防止浮点无限增长
            angle.snapTo(angle.value % 360f)
        }
    }
    val extras = LocalBiliExtras.current
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = angle.value }
            .drawBehind {
                val radius = size.minDimension / 2f
                // 盘体
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF2A2B2E),
                            Color(0xFF141518),
                            Color(0xFF0B0C0E),
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                )
                // 细沟槽
                var groove = radius * 0.92f
                var step = 0
                while (groove > radius * 0.42f) {
                    drawCircle(
                        color = Color.White.copy(alpha = if (step % 3 == 0) 0.055f else 0.028f),
                        radius = groove,
                        style = Stroke(width = 0.6.dp.toPx()),
                    )
                    groove -= 1.4.dp.toPx()
                    step++
                }
                // 一道高光
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = 0f),
                        ),
                    ),
                    startAngle = 210f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = radius * 0.5f),
                )
                // 中心标签（使用封面提取色）
                val labelRadius = radius * 0.30f
                drawCircle(color = ambient.accent, radius = labelRadius)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.18f),
                    radius = labelRadius,
                    style = Stroke(width = 1.dp.toPx()),
                )
                // 中心孔
                drawCircle(
                    color = extras.background,
                    radius = radius * 0.028f,
                )
                // 标签上的微小反光
                drawArc(
                    color = Color.White.copy(alpha = 0.18f),
                    startAngle = 200f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(center.x - labelRadius, center.y - labelRadius),
                    size = Size(labelRadius * 2f, labelRadius * 2f),
                    style = Stroke(width = labelRadius * 0.55f),
                )
            },
    )
}

/**
 * 封面氛围背景（Spatial 层）。
 *
 * 层叠顺序：
 * 1. 中性背景色（保证对比度基线）；
 * 2. 封面模糊延展（API 31+；低版本自动跳过，用渐变/光斑承担氛围）；
 * 3. 两团柔和的取色光斑；
 * 4. 底部渐变遮罩，让文字/内容始终清晰。
 *
 * 这是页面背景，不是「卡片模糊」：模糊的是封面本身，且透明度很低。
 */
@Composable
fun AmbientBackdrop(
    ambient: ArtworkAmbient,
    coverModel: Any? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val extras = LocalBiliExtras.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(extras.background),
    ) {
        if (coverModel != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AsyncImage(
                model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                    .data(coverModel)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.35f
                        scaleY = 1.35f
                        alpha = if (extras.isDark) 0.34f else 0.28f
                    }
                    .blur(90.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    // 取色光斑：左上主色、右下辅色，非常低的透明度
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ambient.accent.copy(alpha = if (extras.isDark) 0.30f else 0.22f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.18f, size.height * 0.12f),
                            radius = size.maxDimension * 0.62f,
                        ),
                        radius = size.maxDimension * 0.62f,
                        center = Offset(size.width * 0.18f, size.height * 0.12f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ambient.accentSecondary.copy(alpha = if (extras.isDark) 0.16f else 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.92f, size.height * 0.62f),
                            radius = size.maxDimension * 0.55f,
                        ),
                        radius = size.maxDimension * 0.55f,
                        center = Offset(size.width * 0.92f, size.height * 0.62f),
                    )
                    // 上下渐变遮罩：上浅下深，保证内容区对比度
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to extras.background.copy(alpha = 0.10f),
                            0.45f to extras.background.copy(alpha = 0.55f),
                            1f to extras.background.copy(alpha = 0.92f),
                        ),
                    )
                },
        )
        content()
    }
}

/**
 * 编辑式封面标题：封面下方的双行文字（标题 + 艺术家），不用卡片容器。
 */
@Composable
fun ArtworkCaption(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall,
) {
    val extras = LocalBiliExtras.current
    Box(modifier = modifier) {
        androidx.compose.foundation.layout.Column {
            androidx.compose.material3.Text(
                text = title,
                style = titleStyle,
                color = extras.textPrimary,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                androidx.compose.material3.Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = extras.textSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 简单的「封面 + 阴影」缩略图（列表/迷你条用，尺寸由调用方 modifier 决定）。 */
@Composable
fun ArtworkThumb(
    url: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 4.dp,
    elevation: Dp = 6.dp,
) {
    AlbumArtwork(
        url = url,
        modifier = modifier,
        cornerRadius = cornerRadius,
        elevation = elevation,
    )
}
