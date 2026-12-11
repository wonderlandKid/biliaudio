package com.wonderlandkid.biliaudio.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.wonderlandkid.biliaudio.util.Diag
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val SEED_KEY = "last_seed_v3"
private const val COVER_SAMPLE_SIZE = 96
private val assetsByCover = LruCache<CoverKey, CoverAppearance>(24)

private data class CoverKey(val model: Any, val modifiedAt: Long)
internal data class CoverAppearance(
    val seed: Color,
    val lightTexture: Bitmap? = null,
    val darkTexture: Bitmap? = null,
)

internal val LocalCoverAppearance = compositionLocalOf { CoverAppearance(BiliPink) }

@Composable
internal fun rememberCoverAppearance(cover: Any?, hasTrack: Boolean, fallback: Color): CoverAppearance {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("cover_palette", Context.MODE_PRIVATE) }
    var appearance by remember(prefs) {
        val oldSeed = prefs.getInt("last_seed_v2", fallback.toArgb())
        mutableStateOf(CoverAppearance(Color(prefs.getInt(SEED_KEY, oldSeed))))
    }
    LaunchedEffect(cover, hasTrack) {
        if (!hasTrack) return@LaunchedEffect
        val key = cover?.let { CoverKey(it, (it as? File)?.lastModified() ?: 0L) }
        val assets = if (key == null) null else assetsByCover.get(key) ?: try {
            loadCoverAppearance(context, key)?.also { assetsByCover.put(key, it) }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        ensureActive()
        if (assets == null) {
            if (key != null) Diag.log("Theme", "cover appearance unavailable")
            // 升级或冷启动遇到离线封面时仍可用上次的控件色。
            val coldStartSeed = appearance.seed.takeIf { key != null && appearance.lightTexture == null }
            appearance = CoverAppearance(coldStartSeed ?: fallback)
            return@LaunchedEffect
        }
        appearance = assets
        val argb = assets.seed.toArgb()
        if (prefs.getInt(SEED_KEY, 0) != argb) {
            prefs.edit().putInt(SEED_KEY, argb).remove("last_seed_v2").remove("last_seed").apply()
        }
        Diag.log("Theme", "cover appearance updated neutral=${argb == NEUTRAL_COVER_SEED}")
    }
    return appearance
}

private suspend fun loadCoverAppearance(context: Context, key: CoverKey): CoverAppearance? {
    val request = ImageRequest.Builder(context)
        .data(key.model)
        .size(COVER_SAMPLE_SIZE)
        .allowHardware(false)
        .apply {
            if (key.model is File) memoryCacheKey("${key.model.absolutePath}:${key.modifiedAt}:cover-appearance")
        }
        .build()
    val result = SingletonImageLoader.get(context).execute(request)
    val image = (result as? SuccessResult)?.image ?: return null
    return withContext(Dispatchers.Default) {
        val bitmap = image.asDrawable(context.resources).toBitmap(COVER_SAMPLE_SIZE, COVER_SAMPLE_SIZE)
        val pixels = IntArray(COVER_SAMPLE_SIZE * COVER_SAMPLE_SIZE)
        bitmap.getPixels(pixels, 0, COVER_SAMPLE_SIZE, 0, 0, COVER_SAMPLE_SIZE, COVER_SAMPLE_SIZE)
        val seed = coverSeedFromPixels(pixels) ?: return@withContext null
        val texturePixels = softenedCoverPixels(pixels, COVER_SAMPLE_SIZE)
        val size = COVER_SAMPLE_SIZE / 2
        fun texture(dark: Boolean): Bitmap {
            val colors = IntArray(texturePixels.size) { index -> coverGlowColor(texturePixels[index], dark) }
            return Bitmap.createBitmap(colors, size, size, Bitmap.Config.ARGB_8888)
        }
        CoverAppearance(Color(seed), lightTexture = texture(false), darkTexture = texture(true))
    }
}
