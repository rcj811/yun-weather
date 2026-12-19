package tw.rcj811.yunweather.ui

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import tw.rcj811.yunweather.R
import kotlin.math.max

/**
 * 雨天：隔著佈滿水珠的玻璃看模糊的雨中街景。
 * 靜態小水珠已畫在背景圖裡；會往下滑的水珠與水痕在 GPU 上即時計算折射（Android 13+）。
 */
private const val GLASS_SHADER = """
uniform shader drops;
uniform shader clean;
uniform float2 res;
uniform float time;
uniform float dp;
uniform float amount;

float hash(float n) { return fract(sin(n * 127.1) * 43758.5453); }

// one layer of sliding drops.
// returns (nx, ny, dropMask, wipe); rad receives the radius of the drop hit (px)
float4 layer(float2 p, float cell, float seed, inout float rad) {
    float col = floor(p.x / cell);
    float r0 = hash(col * 1.37 + seed);
    if (r0 > 0.30 + 0.35 * amount) return float4(0.0);
    float r1 = hash(col * 7.11 + seed * 3.1);
    float r2 = hash(col * 3.73 + seed * 9.2);
    float R = cell * (0.13 + 0.12 * r1);
    float travel = res.y + 8.0 * R + 420.0 * dp;
    float speed = (0.022 + 0.045 * r2) * res.y * (0.7 + 0.3 * amount);
    float period = travel / speed;
    float ph = fract((time + r1 * period * 3.0) / period);
    // stick-slip motion: drops pause, then slide
    float k = ph * 16.0;
    float steps = floor(k) + smoothstep(0.35, 1.0, fract(k));
    float y = -4.0 * R + travel * steps / 16.0;
    float base = (col + 0.5) * cell + (r2 - 0.5) * cell * 0.3;
    float xp = base + sin(p.y * 0.017 / dp + col * 2.3) * cell * 0.10;   // path at this pixel's height
    float xd = base + sin(y * 0.017 / dp + col * 2.3) * cell * 0.10;     // path at the drop
    float2 d = p - float2(xd, y);
    d.y *= 0.78;
    float dist = length(d) / R;
    if (dist < 1.0) {
        rad = R;
        return float4(d / R, smoothstep(1.0, 0.86, dist), 0.0);
    }
    float above = y - p.y;
    float trailLen = R * 10.0 + 300.0 * dp * r2;
    if (above > 0.0 && above < trailLen) {
        float fade = 1.0 - above / trailLen;
        float w = R * (0.35 + 0.25 * fade);
        float tx = abs(p.x - xp);
        if (tx < w * 1.4) {
            float sp = R * 1.5;
            float idx = floor(above / sp);
            float cy = idx * sp + sp * 0.5;
            float rr = R * 0.30 * (0.45 + hash(idx + col * 13.0)) * (0.35 + 0.65 * fade);
            float2 dd = float2(p.x - xp - (hash(idx * 3.0 + col) - 0.5) * w, above - cy);
            float dl = length(dd) / rr;
            if (dl < 1.0 && hash(idx * 5.3 + col) > 0.30) {
                rad = rr;
                return float4(dd / rr, smoothstep(1.0, 0.8, dl), 1.0);
            }
            return float4(0.0, 0.0, 0.0, smoothstep(w * 1.4, w * 0.7, tx) * (0.25 + 0.75 * fade));
        }
    }
    return float4(0.0);
}

half4 main(float2 p) {
    float ra = 0.0;
    float rb = 0.0;
    float4 a = layer(p, 95.0 * dp, 1.0, ra);
    float4 b = layer(p + float2(47.0 * dp, 0.0), 140.0 * dp, 7.0, rb);
    half4 col = drops.eval(p);
    float wipe = max(a.w, b.w);
    if (wipe > 0.0) col = mix(col, clean.eval(p), wipe);
    float4 L = a.z > 0.0 ? a : b;
    float R = a.z > 0.0 ? ra : rb;
    if (L.z > 0.0) {
        float2 n = L.xy;
        float h = sqrt(max(0.0, 1.0 - dot(n, n)));
        // a water drop is a tiny lens: the scene appears upside down and sharper
        half4 refr = clean.eval(p - n * R * 2.6 - float2(0.0, R * 0.4));
        float rim = smoothstep(0.32, 0.0, h) * (0.30 + 0.35 * smoothstep(0.3, -0.8, n.y));
        refr.rgb *= (1.04 - rim);
        float cres = smoothstep(0.25, 0.9, n.y) * smoothstep(0.0, 0.5, h) * 0.20;
        refr.rgb += cres;
        float gx = n.x + 0.38;
        float gy = n.y + 0.42;
        refr.rgb += exp(-(gx * gx + gy * gy) * 40.0) * 0.55;
        col = mix(col, refr, L.z);
    }
    return half4(col.rgb, 1.0);
}
"""

@Composable
fun GlassRainView(night: Boolean, amount: Float, animate: Boolean, time: MutableFloatState, modifier: Modifier = Modifier) {
    val drops = ImageBitmap.imageResource(if (night) R.drawable.glass_night else R.drawable.glass_day)
    if (Build.VERSION.SDK_INT >= 33 && animate) {
        val clean = ImageBitmap.imageResource(if (night) R.drawable.glass_night_clean else R.drawable.glass_day_clean)
        GlassShaderCanvas(drops, clean, amount, time, modifier)
    } else {
        Image(bitmap = drops, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    }
}

@RequiresApi(33)
@Composable
private fun GlassShaderCanvas(drops: ImageBitmap, clean: ImageBitmap, amount: Float, time: MutableFloatState, modifier: Modifier) {
    val shader = remember { RuntimeShader(GLASS_SHADER) }
    val dropsShader = remember(drops) {
        BitmapShader(drops.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }
    val cleanShader = remember(clean) {
        BitmapShader(clean.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier) {
        fun crop(bs: BitmapShader, bw: Int, bh: Int) {
            val s = max(size.width / bw, size.height / bh)
            val m = Matrix()
            m.setScale(s, s)
            m.postTranslate((size.width - bw * s) / 2f, (size.height - bh * s) / 2f)
            bs.setLocalMatrix(m)
        }
        crop(dropsShader, drops.width, drops.height)
        crop(cleanShader, clean.width, clean.height)
        shader.setInputShader("drops", dropsShader)
        shader.setInputShader("clean", cleanShader)
        shader.setFloatUniform("res", size.width, size.height)
        shader.setFloatUniform("time", time.floatValue)
        shader.setFloatUniform("dp", density)
        shader.setFloatUniform("amount", amount)
        drawRect(brush)
    }
}
