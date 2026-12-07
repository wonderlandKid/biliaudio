package com.wonderlandkid.biliaudio.ui.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.wonderlandkid.biliaudio.util.Diag
import android.util.LruCache

private const val SEED_KEY = "last_seed_v2"
private val seedsByCover = LruCache<Any, Color>(24)

/** 首帧使用上一次成功的种子色，待当前封面取色完成后更新。 */
@Composable
internal fun rememberCoverAccentColor(cover: Any?, hasTrack: Boolean, fallback: Color): Color {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("cover_palette", Context.MODE_PRIVATE) }
    var accent by remember(prefs) {
        // 旧版缓存可能已放大微弱偏色。首次升级先用中性灰，等当前封面重新取色。
        val initial = if (prefs.contains(SEED_KEY)) prefs.getInt(SEED_KEY, fallback.toArgb())
        else if (prefs.contains("last_seed")) NEUTRAL_COVER_SEED else fallback.toArgb()
        mutableStateOf(Color(initial))
    }
    LaunchedEffect(cover, hasTrack) {
        if (!hasTrack) return@LaunchedEffect
        val seed = if (cover == null) fallback else seedsByCover.get(cover) ?: try {
            withContext(Dispatchers.IO) { extractAccent(context, cover) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Diag.log("Theme", "cover accent unavailable type=${cover.javaClass.simpleName}")
            null
        }
        if (seed != null) {
            if (cover != null) seedsByCover.put(cover, seed)
            accent = seed
            val argb = seed.toArgb()
            if (!prefs.contains(SEED_KEY) || prefs.getInt(SEED_KEY, 0) != argb) {
                prefs.edit().putInt(SEED_KEY, argb).remove("last_seed").apply()
                Diag.log("Theme", "cover palette updated neutral=${argb == NEUTRAL_COVER_SEED}")
            }
        }
    }
    return accent
}

private suspend fun extractAccent(
    context: android.content.Context,
    cover: Any,
): Color? {
    val request = ImageRequest.Builder(context)
        .data(cover)
        .size(96)
        .allowHardware(false)
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val image = (result as? SuccessResult)?.image ?: return null
    val bitmap = image.asDrawable(context.resources).toBitmap(96, 96)
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return coverSeedFromPixels(pixels)?.let { Color(it) }
}
