package com.wonderlandkid.biliaudio.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import com.wonderlandkid.biliaudio.data.net.BiliConstants
import com.wonderlandkid.biliaudio.ui.theme.ArtworkAmbient
import com.wonderlandkid.biliaudio.ui.theme.BiliExtras
import com.wonderlandkid.biliaudio.ui.theme.LocalBiliExtras
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 专辑封面取色（v0.29.0 空间感设计的基础设施）。
 *
 * 设计目标：让**当前页面**的背景/控件强调色来自正在展示的封面，而不是让 Dynamic Color
 * 决定整个 App 的色板。取色结果只作为局部 `ArtworkAmbient` 使用。
 *
 * 实现要点（不引入 Palette 依赖）：
 * - 用 OkHttp（带 B 站 UA/Referer）或直接读本地文件取字节，BitmapFactory 降采样到 ≤48px；
 * - 对饱和度足够高的像素做色相直方图分箱，取加权最多的两个箱求平均，得到主/辅色；
 * - 在暗色主题里提亮并压低饱和，在亮色主题里压暗，再与背景色混合出柔和氛围渐变；
 * - 结果按「封面模型 + 明暗」缓存（LruCache），翻页/返回不会重复解码。
 */
private object ArtworkColorCache {
    private val cache = object : LruCache<String, ArtworkAmbient>(48) {}

    fun get(key: String): ArtworkAmbient? = cache.get(key)

    fun put(key: String, value: ArtworkAmbient) {
        cache.put(key, value)
    }
}

private val paletteHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", BiliConstants.USER_AGENT)
                    .header("Referer", BiliConstants.REFERER)
                    .build(),
            )
        }
        .build()
}

/**
 * 记住某个封面模型对应的氛围色。
 *
 * @param model 与 `CoverImage(url = ...)` 相同的封面模型（[File] / http URL / null）
 */
@Composable
fun rememberArtworkAmbient(model: Any?): ArtworkAmbient {
    val extras = LocalBiliExtras.current
    val tertiary = MaterialTheme.colorScheme.tertiary
    val fallback = remember(extras, tertiary) { fallbackAmbient(extras, tertiary) }
    val cacheKey = model?.toString()?.let { "$it|${extras.isDark}" }
    val initial = cacheKey?.let { ArtworkColorCache.get(it) } ?: fallback
    var ambient by remember(cacheKey) { mutableStateOf(initial) }
    val context = LocalContext.current

    LaunchedEffect(cacheKey) {
        if (cacheKey == null || model == null) {
            ambient = fallback
            return@LaunchedEffect
        }
        val cached = ArtworkColorCache.get(cacheKey)
        if (cached != null) {
            ambient = cached
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching { extractAmbient(context, model, extras) }.getOrNull()
        }
        if (loaded != null) {
            ArtworkColorCache.put(cacheKey, loaded)
            ambient = loaded
        }
    }
    return ambient
}

private fun fallbackAmbient(extras: BiliExtras, tertiary: Color): ArtworkAmbient = ArtworkAmbient(
    accent = extras.accent,
    accentSecondary = tertiary,
    backdropTop = if (extras.isDark) {
        ColorUtils.blendARGB(extras.accent.toArgb(), extras.background.toArgb(), 0.82f).let(::Color)
    } else {
        ColorUtils.blendARGB(extras.accent.toArgb(), extras.background.toArgb(), 0.90f).let(::Color)
    },
    backdropBottom = extras.background,
    isDark = extras.isDark,
)

// ---------------------------------------------------------------------------
// 解码 + 取色
// ---------------------------------------------------------------------------

private fun extractAmbient(context: Context, model: Any, extras: BiliExtras): ArtworkAmbient? {
    val bitmap = decodeSmallBitmap(context, model) ?: return null
    try {
        val hsl = FloatArray(3)
        val bins = HashMap<Int, BinAccumulator>()
        var totalSaturation = 0f
        var colorfulPixels = 0

        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val argb = bitmap.getPixel(x, y)
                ColorUtils.colorToHSL(argb, hsl)
                val hue = hsl[0]
                val saturation = hsl[1]
                val lightness = hsl[2]
                // 忽略近灰/近黑/近白像素：音乐封面大多有明确的主题色块
                if (saturation < 0.10f || lightness < 0.06f || lightness > 0.96f) continue
                colorfulPixels++
                totalSaturation += saturation
                // 色相 30°/箱、饱和度 4 档、明度 2 档
                val hueBin = (hue / 30f).toInt().coerceIn(0, 11)
                val satBin = (saturation * 4f).toInt().coerceIn(0, 3)
                val lightBin = (lightness * 2f).toInt().coerceIn(0, 1)
                val key = (hueBin shl 4) or (satBin shl 1) or lightBin
                bins.getOrPut(key) { BinAccumulator() }.add(argb, saturation)
            }
        }
        if (colorfulPixels < 8) return null
        val ranked = bins.values.sortedByDescending { it.weight }
        val dominant = ranked.getOrNull(0)?.averageColor() ?: return null
        val secondary = ranked.getOrNull(1)?.averageColor() ?: dominant
        val averageSaturation = totalSaturation / colorfulPixels

        val accent = adjustAccent(dominant, extras, averageSaturation)
        val accentSecondary = adjustAccent(secondary, extras, averageSaturation * 0.9f)
        val blend = if (extras.isDark) 0.80f else 0.88f
        val backdropTop = Color(
            ColorUtils.blendARGB(accent.toArgb(), extras.background.toArgb(), blend),
        )
        return ArtworkAmbient(
            accent = accent,
            accentSecondary = accentSecondary,
            backdropTop = backdropTop,
            backdropBottom = extras.background,
            isDark = extras.isDark,
        )
    } finally {
        bitmap.recycle()
    }
}

private class BinAccumulator {
    private var red = 0L
    private var green = 0L
    private var blue = 0L
    private var count = 0L
    var weight = 0f
        private set

    fun add(argb: Int, saturation: Float) {
        red += (argb shr 16) and 0xFF
        green += (argb shr 8) and 0xFF
        blue += argb and 0xFF
        count++
        // 饱和度越高越能代表封面的「主题色」
        weight += 0.25f + saturation
    }

    fun averageColor(): Color {
        if (count == 0L) return Color.Gray
        return Color(
            red = (red / count).toInt(),
            green = (green / count).toInt(),
            blue = (blue / count).toInt(),
        )
    }
}

private fun adjustAccent(color: Color, extras: BiliExtras, averageSaturation: Float): Color {
    val argb = color.toArgb()
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    val saturation = hsl[1].coerceAtLeast(if (averageSaturation < 0.25f) 0.30f else 0.42f)
    val lightness = if (extras.isDark) {
        hsl[2].coerceIn(0.52f, 0.76f)
    } else {
        hsl[2].coerceIn(0.30f, 0.46f)
    }
    var adjusted = ColorUtils.HSLToColor(floatArrayOf(hsl[0], saturation, lightness))
    // 与主题强调色轻微混合，保证取色异常时不至于跳出整体气质
    adjusted = ColorUtils.blendARGB(adjusted, extras.accent.toArgb(), 0.18f)
    return Color(adjusted)
}

private fun decodeSmallBitmap(context: Context, model: Any): Bitmap? {
    val bytes: ByteArray = when (model) {
        is File -> if (model.isFile) runCatching { model.readBytes() }.getOrNull() ?: return null else return null
        is String -> {
            if (!model.startsWith("http", ignoreCase = true)) return null
            val request = Request.Builder().url(model).build()
            runCatching {
                paletteHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    response.body?.bytes() ?: return null
                }
            }.getOrNull() ?: return null
        }

        else -> return null
    }
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 64 || bounds.outHeight / sample > 64) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}
