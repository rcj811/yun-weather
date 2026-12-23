package tw.rcj811.yunweather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.withFrameNanos
import tw.rcj811.yunweather.data.Anim
import tw.rcj811.yunweather.data.Scene
import tw.rcj811.yunweather.data.WeatherInfo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private class Particles(seed: Int, n: Int) {
    val r = Random(seed)
    val x = FloatArray(n) { r.nextFloat() }
    val y = FloatArray(n) { r.nextFloat() }
    val a = FloatArray(n) { r.nextFloat() }
    val b = FloatArray(n) { r.nextFloat() }
    val c = FloatArray(n) { r.nextFloat() }
    val size = n
}

/** 天氣圖卡：背景圖 + 慢速推拉鏡頭 + 天氣動畫（雨、雪、陽光、星星、雲霧、閃電） */
@Composable
fun SceneView(scene: Scene, code: Int, animate: Boolean, modifier: Modifier = Modifier) {
    val anims = remember(scene, code) { WeatherInfo.anims(scene, code) }
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        val start = withFrameNanos { it }
        val base = time.floatValue
        while (true) {
            withFrameNanos { time.floatValue = base + (it - start) / 1_000_000_000f }
        }
    }
    val rain = remember { Particles(11, 420) }
    val glass = remember { Particles(23, 16) }
    val snow = remember { Particles(37, 140) }
    val stars = remember { Particles(41, 80) }
    val blobs = remember { Particles(53, 7) }

    val glassAmount = when {
        Anim.HEAVY_RAIN in anims -> 1.5f
        Anim.RAIN in anims -> 1.0f
        Anim.DRIZZLE in anims -> 0.55f
        else -> 0f
    }
    Box(modifier.clipToBounds()) {
        if (glassAmount > 0f) {
            GlassRainView(scene.night || scene == Scene.THUNDER, glassAmount, animate, time, Modifier.fillMaxSize())
        } else if (scene.back != 0) {
            // photographic layers: sky, drifting clouds, foreground
            Box(Modifier.fillMaxSize().graphicsLayer {
                val t = time.floatValue
                val z = 1.03f + 0.02f * sin(t * 2f * PI.toFloat() / 40f)
                scaleX = z; scaleY = z
            }) {
                Image(painterResource(scene.back), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Image(
                    painterResource(scene.clouds), null,
                    Modifier.fillMaxSize().graphicsLayer {
                        val t = time.floatValue
                        translationX = size.width * 0.035f * sin(t * 2f * PI.toFloat() / 150f)
                        scaleX = 1.06f; scaleY = 1.06f
                    },
                    contentScale = ContentScale.Crop,
                )
                Image(painterResource(scene.front), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        } else Image(
            painter = painterResource(scene.hero),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = time.floatValue
                    val z = 1.05f + 0.035f * sin(t * 2f * PI.toFloat() / 26f)
                    scaleX = z; scaleY = z
                    translationX = size.width * 0.012f * sin(t * 2f * PI.toFloat() / 34f)
                },
        )
        Canvas(Modifier.fillMaxSize()) {
            val t = time.floatValue
            // where the photo's sun sits on screen (image is 1080x1440, cropped to fill)
            val iw = 1600f
            val ih = 1600f
            val sc = max(size.width / iw, size.height / ih)
            val dw = iw * sc
            val dh = ih * sc
            val sun = Offset((size.width - dw) / 2 + scene.sunX * dw, (size.height - dh) / 2 + scene.sunY * dh)
            for (an in anims) when (an) {
                Anim.SUN -> drawSun(sun, t, Color(scene.accent), rays = scene.back == 0 && scene != Scene.CLEAR_DUSK)
                Anim.STARS -> drawStars(stars, t)
                Anim.CLOUDS -> if (glassAmount == 0f && scene.back == 0) drawBlobs(blobs, t, if (scene.night) 0.05f else 0.10f)
                Anim.FOG -> drawFog(blobs, t)
                Anim.DRIZZLE -> drawRain(rain, t, 40, 0.35f, 0.28f, slant = 0.04f)
                Anim.RAIN -> drawRain(rain, t, 70, 0.5f, 0.40f, slant = 0.05f)
                Anim.HEAVY_RAIN -> drawRain(rain, t, 130, 0.7f, 0.50f, slant = 0.08f)
                Anim.SNOW -> drawSnow(snow, t)
                Anim.THUNDER -> drawThunder(t)
                Anim.LIGHT_RAIN -> drawRain(rain, t, 70, 0.6f, 0.35f, slant = 0.06f)
                Anim.GLITTER -> drawGlitter(sun, (size.height - dh) / 2 + 0.665f * dh, t)
                Anim.STORM -> { drawRain(rain, t, 180, 1.1f, 0.6f, slant = 1.15f); drawBlobs(blobs, t * 6f, 0.07f) }
            }
        }
    }
}

private fun DrawScope.drawSun(c: Offset, t: Float, accent: Color, rays: Boolean = true) {
    val pulse = 0.5f + 0.5f * sin(t * 1.3f)
    val w = size.width
    drawCircle(
        Brush.radialGradient(listOf(accent.copy(alpha = 0.22f + 0.10f * pulse), Color.Transparent), c, w * 0.55f),
        radius = w * 0.55f, center = c,
    )
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f + 0.15f * pulse), Color.Transparent), c, w * 0.16f),
        radius = w * 0.16f, center = c,
    )
    if (!rays) return
    // slowly turning light rays
    rotate(t * 4f, c) {
        val rays = 12
        for (i in 0 until rays) {
            val ang = (i * 360f / rays + (i % 3) * 7f) * PI.toFloat() / 180f
            val len = w * (0.75f + 0.25f * ((i * 37) % 5) / 5f)
            val half = 0.035f + 0.02f * (i % 2)
            val p = Path().apply {
                moveTo(c.x, c.y)
                lineTo(c.x + kotlin.math.cos(ang - half) * len, c.y + sin(ang - half) * len)
                lineTo(c.x + kotlin.math.cos(ang + half) * len, c.y + sin(ang + half) * len)
                close()
            }
            val a = 0.05f + 0.04f * sin(t * 0.9f + i)
            drawPath(p, Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), c, len))
        }
    }
    // lens flare along the line through the screen centre
    val center = Offset(size.width / 2, size.height / 2)
    val v = center - c
    val flares = listOf(0.55f to 0.035f, 0.9f to 0.07f, 1.35f to 0.025f, 1.7f to 0.11f)
    flares.forEachIndexed { i, (k, r) ->
        val p = c + v * k
        val col = if (i % 2 == 0) accent else Color(0xFF9FD3FF)
        drawCircle(col.copy(alpha = 0.07f + 0.04f * pulse), radius = w * r, center = p)
    }
}

private fun DrawScope.drawStars(p: Particles, t: Float) {
    for (i in 0 until p.size) {
        val tw = 0.25f + 0.75f * abs(sin(t * (0.6f + p.a[i] * 2.2f) + p.b[i] * 10f))
        val r = (0.6f + p.c[i] * 1.6f) * density
        drawCircle(Color.White.copy(alpha = tw * (0.4f + 0.6f * p.c[i])), r, Offset(p.x[i] * size.width, p.y[i] * size.height * 0.5f))
    }
}

private fun DrawScope.drawBlobs(p: Particles, t: Float, alpha: Float) {
    for (i in 0 until p.size) {
        val w = size.width * (0.45f + p.a[i] * 0.5f)
        val speed = 0.010f + p.b[i] * 0.018f
        val x = ((p.x[i] + t * speed) % 1.7f - 0.35f) * size.width
        val y = (0.04f + p.y[i] * 0.5f) * size.height
        scale(1.8f, 0.7f, Offset(x, y)) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = alpha * (0.6f + 0.4f * p.c[i])), Color.Transparent), Offset(x, y), w / 2),
                radius = w / 2, center = Offset(x, y),
            )
        }
    }
}

private fun DrawScope.drawFog(p: Particles, t: Float) {
    for (i in 0 until p.size) {
        val w = size.width * (0.7f + p.a[i] * 0.6f)
        val dir = if (i % 2 == 0) 1f else -1f
        val x = (((p.x[i] + dir * t * (0.008f + p.b[i] * 0.01f)) % 1.6f + 1.6f) % 1.6f - 0.3f) * size.width
        val y = (0.40f + p.y[i] * 0.5f) * size.height
        scale(2.6f, 0.45f, Offset(x, y)) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), Offset(x, y), w / 2),
                radius = w / 2, center = Offset(x, y),
            )
        }
    }
}

private fun DrawScope.drawRain(p: Particles, t: Float, count: Int, speedK: Float, alphaK: Float, slant: Float = 0.18f) {
    val h = size.height
    val gust = sin(t * 0.35f) * 0.04f + sin(t * 0.9f) * 0.015f
    for (i in 0 until minOf(count, p.size)) {
        val z = p.c[i]                                   // depth: 0 far, 1 near
        val near = z > 0.85f
        val speed = (0.8f + z * 1.1f + p.a[i] * 0.3f) * speedK
        val len = (10f + 28f * z) * (0.5f + p.b[i]) * density * (0.75f + 0.25f * speedK) * (if (near) 2.2f else 1f)
        val ang = slant + gust + (p.a[i] - 0.5f) * 0.10f
        val cycle = (p.y[i] + t * speed) / 1.15f
        val yy = (cycle - floor(cycle)) * 1.15f * h - 0.08f * h
        // new horizontal position on every pass so drops never repeat the same line
        val pass = floor(cycle)
        val rx = ((p.x[i] + pass * 0.618f) % 1f)
        val xx = rx * (size.width * 1.2f + h * kotlin.math.abs(ang)) - size.width * 0.1f - h * maxOf(ang, 0f) + yy * ang
        val a = ((if (near) 0.10f else 0.12f + 0.30f * z) * (0.6f + 0.6f * p.b[i]) * alphaK).coerceAtMost(0.55f)
        val head = Offset(xx, yy)
        val tail = Offset(xx - len * ang, yy - len)
        drawLine(
            Brush.linearGradient(listOf(Color.Transparent, Color(0xFFE6EEF8).copy(alpha = a)), tail, head),
            tail, head,
            strokeWidth = (if (near) 4.5f else 0.6f + 1.2f * z) * density, cap = StrokeCap.Round,
        )
    }
}

/** 玻璃上慢慢滑落的水珠 */
private fun DrawScope.drawGlass(p: Particles, t: Float, count: Int) {
    for (i in 0 until minOf(count, p.size)) {
        val r = (3f + p.a[i] * 8f) * density
        val v = 0.004f + p.b[i] * p.b[i] * 0.05f
        val y = ((p.y[i] + t * v) % 1.1f) * size.height
        val x = p.x[i] * size.width + sin(t * 0.3f + i) * 2f * density
        val c = Offset(x, y)
        // short wet trail
        drawLine(Color.White.copy(alpha = 0.06f), Offset(x, y - r * 6), c, strokeWidth = r * 0.6f, cap = StrokeCap.Round)
        drawCircle(Color(0x33000000), r * 1.05f, c + Offset(0f, r * 0.2f))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.10f), Color(0x22FFFFFF), Color(0x44000000)), c, r),
            r, c,
        )
        drawCircle(Color.White.copy(alpha = 0.35f), r, c, style = Stroke(width = 0.8f * density))
        drawCircle(Color.White.copy(alpha = 0.75f), r * 0.22f, c + Offset(-r * 0.35f, -r * 0.4f))
    }
}

private fun DrawScope.drawSnow(p: Particles, t: Float) {
    for (i in 0 until p.size) {
        val z = p.c[i]                         // depth: 0 far .. 1 near
        val v = 0.02f + z * 0.05f + p.a[i] * 0.015f
        val cyc = p.y[i] + t * v
        val y = ((cyc - floor(cyc)) * 1.1f - 0.05f) * size.height
        val x = ((p.x[i] + floor(cyc) * 0.37f) % 1f + 0.025f * sin(t * (0.3f + p.b[i] * 0.5f) + i)) * size.width
        val c = Offset(x, y)
        if (z > 0.93f) {
            // big, out-of-focus flake close to the lens
            val r = (6f + 8f * p.b[i]) * density
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.18f), Color.Transparent), c, r), r, c)
        } else {
            val r = (0.8f + z * z * 2.8f) * density
            drawCircle(Color.White.copy(alpha = 0.45f + 0.5f * z), r, c)
        }
    }
}

private fun boltPath(path: Path, x1: Float, y1: Float, x2: Float, y2: Float, disp0: Float, r: Random, depth: Int, branches: MutableList<FloatArray>) {
    var xs = floatArrayOf(x1, x2)
    var ys = floatArrayOf(y1, y2)
    var disp = disp0
    repeat(6) {
        val n = xs.size
        val nx = FloatArray(n * 2 - 1)
        val ny = FloatArray(n * 2 - 1)
        for (i in 0 until n - 1) {
            nx[2 * i] = xs[i]; ny[2 * i] = ys[i]
            val mx = (xs[i] + xs[i + 1]) / 2
            val my = (ys[i] + ys[i + 1]) / 2
            val dx = -(ys[i + 1] - ys[i]); val dy = xs[i + 1] - xs[i]
            val l = kotlin.math.sqrt(dx * dx + dy * dy) + 1e-3f
            val o = (r.nextFloat() - 0.5f) * disp
            nx[2 * i + 1] = mx + dx / l * o; ny[2 * i + 1] = my + dy / l * o
        }
        nx[nx.size - 1] = xs[n - 1]; ny[ny.size - 1] = ys[n - 1]
        xs = nx; ys = ny; disp *= 0.55f
    }
    path.moveTo(xs[0], ys[0])
    for (i in 1 until xs.size) path.lineTo(xs[i], ys[i])
    if (depth < 2) {
        val count = if (depth == 0) 2 + r.nextInt(3) else r.nextInt(2)
        repeat(count) {
            val i = xs.size / 6 + r.nextInt(xs.size * 2 / 3)
            val ang = kotlin.math.atan2(y2 - y1, x2 - x1) + (r.nextFloat() - 0.5f) * 1.6f
            val len = kotlin.math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1)) * (0.25f + r.nextFloat() * 0.3f)
            branches.add(floatArrayOf(xs[i], ys[i], xs[i] + kotlin.math.cos(ang) * len, ys[i] + kotlin.math.sin(ang) * len, (depth + 1).toFloat()))
        }
    }
}

/** 雷雨：每隔幾秒一道會分岔的閃電，照亮雲層 */
private fun DrawScope.drawThunder(t: Float) {
    val period = 5.5f
    val cycle = floor(t / period).toInt()
    val ph = t - cycle * period
    val flash = when {
        ph < 0.10f -> 1f - ph / 0.10f * 0.3f
        ph < 0.18f -> 0.35f
        ph < 0.30f -> 0.9f * (1 - (ph - 0.18f) / 0.12f)
        ph < 0.75f -> 0.25f * (1 - (ph - 0.30f) / 0.45f)
        else -> 0f
    }
    if (flash <= 0f) return
    val r = Random(cycle * 7919 + 3)
    val bolts = 1 + r.nextInt(2)
    val tint = Color(0xFFB8C4FF)
    for (b in 0 until bolts) {
        val x1 = size.width * (0.15f + r.nextFloat() * 0.7f)
        val y1 = size.height * (0.30f + r.nextFloat() * 0.12f)
        val x2 = x1 + (r.nextFloat() - 0.5f) * size.width * 0.3f
        val y2 = size.height * (0.92f + r.nextFloat() * 0.06f)
        // light inside the clouds around the bolt
        val c = Offset((x1 + x2) / 2, (y1 + y2) / 2)
        drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.45f * flash), Color.Transparent), c, size.width * 0.6f), size.width * 0.6f, c)
        val main = Path()
        val branches = mutableListOf<FloatArray>()
        boltPath(main, x1, y1, x2, y2, (y2 - y1) * 0.22f, r, 0, branches)
        val small = Path()
        var k = 0
        while (k < branches.size) {
            val br = branches[k]
            boltPath(small, br[0], br[1], br[2], br[3], (br[3] - br[1]).coerceAtLeast(20f) * 0.25f, r, br[4].toInt(), branches)
            k++
            if (k > 12) break
        }
        val a = flash.coerceAtMost(1f)
        drawPath(main, tint.copy(alpha = a * 0.25f), style = Stroke(16f * density, cap = StrokeCap.Round))
        drawPath(main, tint.copy(alpha = a * 0.5f), style = Stroke(6f * density, cap = StrokeCap.Round))
        drawPath(main, Color.White.copy(alpha = a), style = Stroke(2.2f * density, cap = StrokeCap.Round))
        drawPath(small, tint.copy(alpha = a * 0.35f), style = Stroke(4f * density, cap = StrokeCap.Round))
        drawPath(small, Color.White.copy(alpha = a * 0.85f), style = Stroke(1.1f * density, cap = StrokeCap.Round))
    }
    drawRect(tint.copy(alpha = 0.12f * flash), size = Size(size.width, size.height))
}

/** 夕陽在海面上的波光 */
private fun DrawScope.drawGlitter(sun: Offset, horizonY: Float, t: Float) {
    val frame = floor(t * 5f).toInt()
    val r = Random(frame)
    val h = size.height - horizonY
    for (i in 0 until 70) {
        val k = r.nextFloat()
        val tt = k * k
        val y = horizonY + 3f * density + tt * h
        val x = sun.x + (r.nextFloat() + r.nextFloat() + r.nextFloat() - 1.5f) * (10f + 90f * tt) * density
        val w = (3f + 9f * tt) * density
        val a = 0.25f + 0.55f * r.nextFloat()
        drawLine(Color(0xFFFFD79A).copy(alpha = a), Offset(x - w, y), Offset(x + w, y), strokeWidth = (1f + 1.5f * tt) * density, cap = StrokeCap.Round)
    }
}
