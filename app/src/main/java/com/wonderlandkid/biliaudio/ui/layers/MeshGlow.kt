package com.wonderlandkid.biliaudio.ui.layers

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.wonderlandkid.biliaudio.ui.DiagTag
import com.wonderlandkid.biliaudio.ui.theme.GridSize
import com.wonderlandkid.biliaudio.util.Diag
import kotlin.math.PI

// 两组周期不同的波沿不同方向扭曲采样坐标，边缘逐渐固定以免拉长边界像素。
private const val Warp = """
uniform shader artwork;
uniform float2 extent;
uniform float angle;
uniform float cells;
half4 main(float2 p) {
    float2 uv = p / extent;
    float2 edge = 4.0 * uv * (1.0 - uv);
    float2 wave = sin(uv.yx * float2(5.4, 4.7) + float2(angle, -angle));
    wave += 0.43 * cos(uv * 3.8 + float2(2.0, 3.0) * angle + wave.yx);
    float2 q = (uv + 0.12 * edge * wave) * cells;
    float2 f = fract(q);
    return artwork.eval(floor(q) + f*f*(3.0 - 2.0*f) + 0.5);
}
"""

@RequiresApi(33)
internal fun meshRenderer(colors: IntArray): ((Float, () -> Float) -> Modifier)? = try {
    val bitmap = Bitmap.createBitmap(colors, GridSize, GridSize, Bitmap.Config.ARGB_8888)
    val texture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
    }
    val effect = RuntimeShader(Warp).apply {
        setInputShader("artwork", texture)
        setFloatUniform("cells", (GridSize - 1).toFloat())
        setFloatUniform("angle", 0f)
        setFloatUniform("extent", 1f, 1f)
    }
    val paint = Paint().apply { shader = effect }
    val renderer: (Float, () -> Float) -> Modifier = { opacity, phase ->
        Modifier.drawWithCache {
            paint.alpha = (opacity * 255).toInt()
            effect.setFloatUniform("extent", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            onDrawBehind {
                effect.setFloatUniform("angle", phase() * (2 * PI).toFloat())
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            }
        }
    }
    renderer
} catch (error: RuntimeException) {
    Diag.log(DiagTag.SURFACE, "glow mesh fallback=${error.javaClass.simpleName}")
    null
}
