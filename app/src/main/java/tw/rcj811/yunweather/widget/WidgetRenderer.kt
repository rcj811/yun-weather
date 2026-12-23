package tw.rcj811.yunweather.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** 小工具要顯示的內容（已整理成字串） */
data class WData(
    val city: String,
    val temp: String,
    val cond: String,
    val hi: String,
    val lo: String,
    val pop: Int,
    val icon: Int,
    val hours: List<WHour>,
    val days: List<WDay>,
)

data class WHour(val label: String, val icon: Int, val temp: String)
data class WDay(val name: String, val icon: Int, val lo: String, val hi: String, val pop: Int)

/** 時鐘位置與大小（交給系統 TextClock 顯示，才會每分鐘自己跳） */
class ClockSpec(val visible: Boolean, val padLeftPx: Int, val padTopPx: Int, val clockPx: Float, val datePx: Float)

class Rendered(val bitmap: Bitmap, val clock: ClockSpec)

/**
 * 小工具的文字與圖示由 App 自己畫成一張透明圖，再疊在動畫背景上。
 * 每一行字都先量寬度，放不下就縮小；整體高度放不下就整組等比例縮小，所以不會斷行或被切掉。
 * 座標單位一律是 dp，最後再依螢幕密度放大成像素。
 */
object WidgetRenderer {
    const val KIND_SMALL = 0
    const val KIND_CLOCK = 1
    const val KIND_HOURLY = 2
    const val KIND_LARGE = 3

    private val defaultSize = arrayOf(floatArrayOf(160f, 160f), floatArrayOf(330f, 160f), floatArrayOf(330f, 85f), floatArrayOf(330f, 330f))
    private const val MAX_BITMAP_PX = 1_100_000f   // keep well under the launcher's RemoteViews memory limit

    private val tfReg: Typeface = Typeface.DEFAULT
    private val tfLight: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val tfThin: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    private val tfMed: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val SOFT = 0xE6FFFFFF.toInt()
    private const val BLUE = 0xFFA9D4FF.toInt()

    // longest strings the system clock can show, used to size the TextClock
    const val CLOCK_SAMPLE = "00:00"
    const val DATE_SAMPLE = "12月31日 星期三"

    // ---------------------------------------------------------------- drawing ops
    private sealed class Op {
        class T(val text: String, val x: Float, val base: Float, val size: Float, val tf: Typeface, val align: Paint.Align, val color: Int) : Op()
        class I(val res: Int, val r: RectF) : Op()
        class P(val r: RectF, val radius: Float, val color: Int) : Op()
    }

    private val mp = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private fun width(text: String, size: Float, tf: Typeface): Float {
        mp.typeface = tf; mp.textSize = size
        return mp.measureText(text)
    }

    private fun ascent(size: Float, tf: Typeface): Float { mp.typeface = tf; mp.textSize = size; return -mp.fontMetrics.ascent }
    private fun descent(size: Float, tf: Typeface): Float { mp.typeface = tf; mp.textSize = size; return mp.fontMetrics.descent }
    private fun lineH(size: Float, tf: Typeface) = ascent(size, tf) + descent(size, tf)

    /** largest size ≤ start whose text fits maxW (never below min) */
    fun fit(text: String, maxW: Float, start: Float, min: Float, tf: Typeface): Float {
        if (text.isEmpty() || maxW <= 0f) return start
        val w = width(text, start, tf)
        if (w <= maxW) return start
        return max(min, start * maxW / w * 0.99f)
    }

    private fun ellipsize(text: String, maxW: Float, size: Float, tf: Typeface): String {
        if (width(text, size, tf) <= maxW) return text
        mp.typeface = tf; mp.textSize = size
        return TextUtils.ellipsize(text, mp, maxW, TextUtils.TruncateAt.END).toString()
    }

    private class Builder {
        val ops = mutableListOf<Op>()
        var overflow = false
        fun text(t: String, x: Float, base: Float, size: Float, tf: Typeface, align: Paint.Align = Paint.Align.LEFT, color: Int = WHITE, maxW: Float = Float.MAX_VALUE) {
            val s = ellipsize(t, maxW, size, tf)
            ops.add(Op.T(s, x, base, size, tf, align, color))
        }
        fun icon(res: Int, l: Float, t: Float, size: Float) = ops.add(Op.I(res, RectF(l, t, l + size, t + size)))
        fun panel(r: RectF, radius: Float, color: Int) = ops.add(Op.P(r, radius, color))
    }

    // ---------------------------------------------------------------- public
    fun render(ctx: Context, kind: Int, widthDp: Float, heightDp: Float, data: WData?): Rendered {
        val w = if (widthDp > 40f) widthDp else defaultSize[kind][0]
        val h = if (heightDp > 30f) heightDp else defaultSize[kind][1]
        val density = ctx.resources.displayMetrics.density
        var pxPerDp = density
        if (w * h * pxPerDp * pxPerDp > MAX_BITMAP_PX) pxPerDp = sqrt(MAX_BITMAP_PX / (w * h))
        val bmp = Bitmap.createBitmap(max(1, (w * pxPerDp).toInt()), max(1, (h * pxPerDp).toInt()), Bitmap.Config.ARGB_8888)

        var clock = ClockSpec(false, 0, 0, 0f, 0f)
        val b: Builder = if (data == null) emptyLayout(w, h) else {
            // shrink everything together until it fits
            fun layout(f: Float): Pair<Builder, ClockSpec?> = when (kind) {
                KIND_SMALL -> small(w, h, data, f) to null
                KIND_CLOCK -> clockLayout(w, h, data, f, density)
                KIND_HOURLY -> hourly(w, h, data, f) to null
                else -> large(w, h, data, f) to null
            }
            var f = 1f
            var res = layout(f)
            while (res.first.overflow && f >= 0.45f) {
                f *= 0.92f
                res = layout(f)
            }
            res.second?.let { clock = it }
            res.first
        }
        draw(ctx, Canvas(bmp), b, pxPerDp)
        return Rendered(bmp, clock)
    }

    private fun draw(ctx: Context, c: Canvas, b: Builder, scale: Float) {
        c.scale(scale, scale)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val ip = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (op in b.ops) when (op) {
            is Op.T -> {
                p.typeface = op.tf; p.textSize = op.size; p.textAlign = op.align; p.color = op.color
                p.setShadowLayer(max(2f, op.size * 0.12f), 0f, max(0.6f, op.size * 0.03f), 0x99000000.toInt())
                c.drawText(op.text, op.x, op.base, p)
            }
            is Op.I -> icons(ctx, op.res)?.let { c.drawBitmap(it, null, op.r, ip) }
            is Op.P -> { p.clearShadowLayer(); p.color = op.color; c.drawRoundRect(op.r, op.radius, op.radius, p) }
        }
    }

    private val iconCache = HashMap<Int, Bitmap>()
    private fun icons(ctx: Context, res: Int): Bitmap? = iconCache.getOrPut(res) {
        BitmapFactory.decodeResource(ctx.resources, res) ?: return null
    }

    private fun popText(pop: Int) = if (pop > 0) "☂${pop}%" else ""
    private fun rangeText(d: WData) = "↑${d.hi} ↓${d.lo}"

    private fun emptyLayout(w: Float, h: Float): Builder {
        val b = Builder()
        val pad = min(w, h) * 0.1f
        val s = fit("點我更新天氣", w - 2 * pad, min(h * 0.14f, 18f), 9f, tfReg)
        b.text("點我更新天氣", pad, h / 2 + s / 3, s, tfReg, maxW = w - 2 * pad)
        return b
    }

    // ---------------------------------------------------------------- 小方塊
    private fun small(w: Float, h: Float, d: WData, f: Float): Builder {
        val b = Builder()
        val pad = min(w, h) * 0.085f
        val innerW = w - 2 * pad
        if (w / h < 1.45f) {
            // square: city + icon on top, temperature, condition, range at the bottom
            val iconS = min(h * 0.26f, w * 0.30f) * f
            b.icon(d.icon, w - pad - iconS, pad, iconS)
            val cityS = fit(d.city, innerW - iconS - pad * 0.4f, min(h * 0.105f, iconS * 0.6f) * max(f, 0.8f), 8f, tfMed)
            b.text(d.city, pad, pad + ascent(cityS, tfMed), cityS, tfMed, maxW = innerW - iconS - pad * 0.4f)

            val line3 = rangeText(d) + (if (d.pop > 0) "  " + popText(d.pop) else "")
            val s3 = fit(line3, innerW, h * 0.092f * f, 7f, tfReg)
            val s2 = fit(d.cond, innerW, h * 0.10f * f, 7f, tfReg)
            val base3 = h - pad - descent(s3, tfReg)
            b.text(line3, pad, base3, s3, tfReg, color = SOFT, maxW = innerW)
            val top3 = base3 - ascent(s3, tfReg)
            val b2 = top3 - s2 * 0.12f - descent(s2, tfReg)
            b.text(d.cond, pad, b2, s2, tfReg, maxW = innerW)
            val top2 = b2 - ascent(s2, tfReg)
            // temperature fills what is left between the icon row and the condition line
            val avail = top2 - (pad + iconS) - h * 0.02f
            var ts = fit(d.temp, innerW, h * 0.40f * f, 10f, tfLight)
            ts = min(ts, avail / 0.80f)
            val tBase = top2 - h * 0.03f
            b.text(d.temp, pad - ts * 0.04f, tBase, ts, tfLight)
            if (ts < 14f || avail < 10f) b.overflow = true
        } else {
            // wide: temperature + text on the left, icon + city on the right
            val leftW = w * 0.56f - pad
            val rightW = w - leftW - 3 * pad
            val iconS = min(h * 0.40f, rightW) * f
            b.icon(d.icon, w - pad - iconS, pad, iconS)
            val cityS = fit(d.city, rightW, h * 0.11f * f, 7f, tfMed)
            b.text(d.city, w - pad, h - pad - descent(cityS, tfMed), cityS, tfMed, Paint.Align.RIGHT, maxW = rightW)
            val popS = if (d.pop > 0) fit(popText(d.pop), rightW, h * 0.10f * f, 7f, tfReg) else 0f
            if (d.pop > 0) b.text(popText(d.pop), w - pad, h - pad - lineH(cityS, tfMed) - descent(popS, tfReg) - h * 0.02f, popS, tfReg, Paint.Align.RIGHT, BLUE, rightW)

            val line3 = rangeText(d)
            val s3 = fit(line3, leftW, h * 0.10f * f, 7f, tfReg)
            val s2 = fit(d.cond, leftW, h * 0.11f * f, 7f, tfReg)
            val base3 = h - pad - descent(s3, tfReg)
            b.text(line3, pad, base3, s3, tfReg, color = SOFT, maxW = leftW)
            val b2 = base3 - ascent(s3, tfReg) - s2 * 0.12f - descent(s2, tfReg)
            b.text(d.cond, pad, b2, s2, tfReg, maxW = leftW)
            val top2 = b2 - ascent(s2, tfReg)
            val avail = top2 - pad
            var ts = fit(d.temp, leftW, h * 0.48f * f, 10f, tfLight)
            ts = min(ts, avail / 0.82f)
            b.text(d.temp, pad - ts * 0.04f, top2 - h * 0.03f, ts, tfLight)
            if (ts < 14f || iconS + lineH(cityS, tfMed) + (if (d.pop > 0) lineH(popS, tfReg) else 0f) > h - 2 * pad) b.overflow = true
        }
        return b
    }

    // ---------------------------------------------------------------- 時鐘
    private fun clockLayout(w: Float, h: Float, d: WData, f: Float, density: Float): Pair<Builder, ClockSpec> {
        val b = Builder()
        val pad = min(w, h) * 0.09f
        val line = rangeText(d) + (if (d.pop > 0) "  " + popText(d.pop) else "")
        if (w / h >= 1.7f) {
            // wide: big clock on the left, weather on the right (each side gets its own width)
            val leftW = w * 0.50f - pad
            val rightX = w * 0.52f
            val rightW = w - pad - rightX
            var cs = fit(CLOCK_SAMPLE, leftW, h * 0.42f * f, 12f, tfThin)
            cs = min(cs, (h - 2 * pad) * 0.62f / (lineH(1f, tfThin)))
            var ds = fit(DATE_SAMPLE, leftW, h * 0.11f * f, 7f, tfReg)
            val total = lineH(cs, tfThin) + h * 0.03f + lineH(ds, tfReg)
            if (total > h - 2 * pad) { val k = (h - 2 * pad) / total; cs *= k; ds *= k }
            val top = (h - (lineH(cs, tfThin) + h * 0.03f + lineH(ds, tfReg))) / 2
            val spec = ClockSpec(true, (pad * density).toInt(), (top * density).toInt(), cs * density, ds * density)

            // right column, right-aligned: icon+temp / condition / range+pop / city
            val rowH = h - 2 * pad
            val s2 = fit(d.cond, rightW, rowH * 0.13f * f, 7f, tfReg)
            val s3 = fit(line, rightW, rowH * 0.12f * f, 7f, tfReg)
            val s4 = fit(d.city, rightW, rowH * 0.12f * f, 7f, tfMed)
            val restH = lineH(s2, tfReg) + lineH(s3, tfReg) + lineH(s4, tfMed) + rowH * 0.06f
            val topRowH = rowH - restH
            val iconS = min(topRowH * 0.95f, rightW * 0.38f)
            var ts = fit(d.temp, rightW - iconS - pad * 0.3f, topRowH / 0.95f, 9f, tfLight)
            ts = min(ts, topRowH / 0.95f)
            var y = pad
            val tBase = y + topRowH * 0.86f
            b.text(d.temp, w - pad, tBase, ts, tfLight, Paint.Align.RIGHT)
            val tw = width(d.temp, ts, tfLight)
            b.icon(d.icon, w - pad - tw - iconS - pad * 0.2f, y + (topRowH - iconS) / 2, iconS)
            y += topRowH + rowH * 0.02f
            b.text(d.cond, w - pad, y + ascent(s2, tfReg), s2, tfReg, Paint.Align.RIGHT, maxW = rightW); y += lineH(s2, tfReg) + rowH * 0.02f
            b.text(line, w - pad, y + ascent(s3, tfReg), s3, tfReg, Paint.Align.RIGHT, SOFT, rightW); y += lineH(s3, tfReg) + rowH * 0.02f
            b.text(d.city, w - pad, y + ascent(s4, tfMed), s4, tfMed, Paint.Align.RIGHT, SOFT, rightW); y += lineH(s4, tfMed)
            if (topRowH < 14f || ts < 12f || y > h - pad + 0.5f) b.overflow = true
            return b to spec
        }
        // narrow / tall: clock + date on top, weather on one line at the bottom
        val innerW = w - 2 * pad
        val wy = h - pad
        val ws = fit("${d.temp}  ${d.cond}  $line", innerW - h * 0.2f, h * 0.12f * f, 7f, tfReg)
        val iconS = min(h * 0.22f, lineH(ws, tfReg) * 1.6f)
        val weatherTop = wy - max(iconS, lineH(ws, tfReg))
        b.icon(d.icon, pad, weatherTop + (max(iconS, lineH(ws, tfReg)) - iconS) / 2, iconS)
        val wtext = "${d.temp}  ${d.cond}  $line"
        b.text(wtext, pad + iconS + pad * 0.3f, wy - descent(ws, tfReg) - (max(iconS, lineH(ws, tfReg)) - lineH(ws, tfReg)) / 2, ws, tfReg, maxW = innerW - iconS - pad * 0.3f)
        val topH = weatherTop - pad - h * 0.04f
        var cs = fit(CLOCK_SAMPLE, innerW, topH * 0.75f / lineH(1f, tfThin) * f, 12f, tfThin)
        var ds = fit(DATE_SAMPLE, innerW, h * 0.10f * f, 7f, tfReg)
        val total = lineH(cs, tfThin) + lineH(ds, tfReg) + h * 0.02f
        if (total > topH) { val k = topH / total; cs *= k; ds *= k }
        val spec = ClockSpec(true, (pad * density).toInt(), (pad * density).toInt(), cs * density, ds * density)
        if (cs < 12f || topH < 20f) b.overflow = true
        return b to spec
    }

    // ---------------------------------------------------------------- 逐時
    private fun hourly(w: Float, h: Float, d: WData, f: Float): Builder {
        val b = Builder()
        val pad = min(w, h) * 0.10f
        val leftW = min(w * 0.27f, h * 1.6f)
        var ts = fit(d.temp, leftW - pad, h * 0.46f * f, 9f, tfLight)
        var cs = fit(d.city, leftW - pad, h * 0.15f * f, 7f, tfMed)
        val blockH = ts * 0.80f + h * 0.05f + lineH(cs, tfMed)
        if (blockH > h - 2 * pad) { val k = (h - 2 * pad) / blockH; ts *= k; cs *= k }
        val top = (h - (ts * 0.80f + h * 0.05f + lineH(cs, tfMed))) / 2
        b.text(d.temp, pad - ts * 0.04f, top + ts * 0.80f, ts, tfLight)
        b.text(d.city, pad, top + ts * 0.80f + h * 0.05f + ascent(cs, tfMed), cs, tfMed, color = SOFT, maxW = leftW - pad)

        val x0 = leftW + pad * 0.3f
        val avail = w - x0 - pad * 0.6f
        val n = (avail / 44f).toInt().coerceIn(2, 6).coerceAtMost(d.hours.size)
        if (n <= 0) return b
        val cw = avail / n
        var s1 = h * 0.16f * f; var s3 = h * 0.18f * f; var iconS = min(h * 0.33f * f, cw * 0.7f)
        for (hr in d.hours.take(n)) { s1 = min(s1, fit(hr.label, cw * 0.95f, s1, 6f, tfReg)); s3 = min(s3, fit(hr.temp, cw * 0.95f, s3, 6f, tfReg)) }
        val colH = lineH(s1, tfReg) + iconS + lineH(s3, tfReg) + h * 0.04f
        if (colH > h - pad) b.overflow = true
        val cy = (h - colH) / 2
        d.hours.take(n).forEachIndexed { i, hr ->
            val cx = x0 + cw * i + cw / 2
            b.text(hr.label, cx, cy + ascent(s1, tfReg), s1, tfReg, Paint.Align.CENTER, SOFT, cw * 0.95f)
            b.icon(hr.icon, cx - iconS / 2, cy + lineH(s1, tfReg) + h * 0.02f, iconS)
            b.text(hr.temp, cx, cy + lineH(s1, tfReg) + iconS + h * 0.04f + ascent(s3, tfReg), s3, tfReg, Paint.Align.CENTER, maxW = cw * 0.95f)
        }
        return b
    }

    // ---------------------------------------------------------------- 大張
    private fun large(w: Float, h: Float, d: WData, f: Float): Builder {
        val b = Builder()
        val pad = min(w, h) * 0.06f
        val innerW = w - 2 * pad
        // header
        val iconS = min(h * 0.20f, w * 0.26f) * f
        b.icon(d.icon, w - pad - iconS, pad, iconS)
        val textW = innerW - iconS - pad * 0.4f
        val cityS = fit(d.city, textW, h * 0.055f * f, 7f, tfMed)
        var y = pad
        b.text(d.city, pad, y + ascent(cityS, tfMed), cityS, tfMed, maxW = textW); y += lineH(cityS, tfMed)
        val ts = fit(d.temp, textW, h * 0.15f * f, 10f, tfLight)
        y += ts * 0.08f
        b.text(d.temp, pad - ts * 0.04f, y + ts * 0.80f, ts, tfLight); y += ts * 0.86f
        val line = d.cond + "  " + rangeText(d) + (if (d.pop > 0) "  " + popText(d.pop) else "")
        val ls = fit(line, innerW, h * 0.048f * f, 7f, tfReg)
        y += h * 0.01f
        b.text(line, pad, y + ascent(ls, tfReg), ls, tfReg, maxW = innerW); y += lineH(ls, tfReg)
        y = max(y, pad + iconS) + h * 0.025f

        // hourly strip
        val stripH = h * 0.24f * f
        val n = (innerW / 46f).toInt().coerceIn(3, 6).coerceAtMost(d.hours.size)
        if (n > 0) {
            b.panel(RectF(pad, y, w - pad, y + stripH), min(14f, stripH * 0.18f), 0x30000000)
            val cw = innerW / n
            var s1 = stripH * 0.17f; var s3 = stripH * 0.19f
            for (hr in d.hours.take(n)) { s1 = min(s1, fit(hr.label, cw * 0.92f, s1, 6f, tfReg)); s3 = min(s3, fit(hr.temp, cw * 0.92f, s3, 6f, tfReg)) }
            val hIcon = min(stripH - lineH(s1, tfReg) - lineH(s3, tfReg) - stripH * 0.16f, cw * 0.62f)
            val colH = lineH(s1, tfReg) + hIcon + lineH(s3, tfReg) + stripH * 0.06f
            val cy = y + (stripH - colH) / 2
            d.hours.take(n).forEachIndexed { i, hr ->
                val cx = pad + cw * i + cw / 2
                b.text(hr.label, cx, cy + ascent(s1, tfReg), s1, tfReg, Paint.Align.CENTER, SOFT, cw * 0.92f)
                b.icon(hr.icon, cx - hIcon / 2, cy + lineH(s1, tfReg) + stripH * 0.03f, hIcon)
                b.text(hr.temp, cx, cy + lineH(s1, tfReg) + hIcon + stripH * 0.06f + ascent(s3, tfReg), s3, tfReg, Paint.Align.CENTER, maxW = cw * 0.92f)
            }
            if (hIcon < 10f) b.overflow = true
            y += stripH + h * 0.02f
        }

        // daily rows
        val remain = h - pad - y
        val rowH = max(24f, h * 0.075f)
        val rows = (remain / rowH).toInt().coerceIn(0, 5).coerceAtMost(d.days.size)
        if (rows < 2) b.overflow = true
        if (rows > 0) {
            val rh = remain / rows
            val nameW = innerW * 0.24f
            val rs = min(rh * 0.42f, h * 0.05f) * max(f, 0.8f)
            val di = min(rh * 0.78f, rs * 1.7f)
            for (i in 0 until rows) {
                val day = d.days[i]
                val cyRow = y + rh * i + rh / 2
                val base = cyRow + (ascent(rs, tfReg) - descent(rs, tfReg)) / 2
                val ns = fit(day.name, nameW, rs, 6f, tfReg)
                b.text(day.name, pad, base, ns, tfReg, maxW = nameW)
                b.icon(day.icon, pad + nameW, cyRow - di / 2, di)
                val range = "${day.lo} / ${day.hi}"
                val rgs = fit(range, innerW * 0.34f, rs, 6f, tfReg)
                b.text(range, w - pad, base, rgs, tfReg, Paint.Align.RIGHT, maxW = innerW * 0.34f)
                if (day.pop > 0) {
                    val pw = innerW - nameW - di - innerW * 0.36f
                    val ps = fit("☂${day.pop}%", pw, rs * 0.9f, 6f, tfReg)
                    b.text("☂${day.pop}%", pad + nameW + di + innerW * 0.04f, base, ps, tfReg, color = BLUE, maxW = pw)
                }
            }
        }
        return b
    }

    /** 測試用的極端資料：長地名、長天氣、雙位數負溫、100% 降雨 */
    fun stressData(icon: Int, hourIcon: Int): WData = WData(
        city = "屏東縣 三地門鄉", temp = "-12°", cond = "雷雨伴冰雹", hi = "38°", lo = "-12°", pop = 100, icon = icon,
        hours = (0 until 6).map { WHour(if (it == 0) "現在" else "${(it + 20) % 24}時", hourIcon, "${-10 + it}°") },
        days = listOf("今天", "明天", "週三", "週四", "週五").mapIndexed { i, n -> WDay(n, hourIcon, "${-12 + i}°", "${36 + i}°", 100 - i * 20) },
    )
}
