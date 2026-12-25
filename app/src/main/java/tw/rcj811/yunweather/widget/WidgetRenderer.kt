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
import tw.rcj811.yunweather.R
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
    val feels: String = "",
)

data class WHour(val label: String, val icon: Int, val temp: String)
data class WDay(val name: String, val icon: Int, val lo: String, val hi: String, val pop: Int)

/** 時鐘由系統 TextClock 顯示（才會每分鐘自己跳），這裡只決定用哪一種排法 */
enum class ClockMode { NONE, WIDE, TALL, CLEAR }

class Rendered(val bitmap: Bitmap, val clock: ClockMode)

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
    const val KIND_CLEAR = 4
    const val KIND_CLEAR_DARK = 5

    private val defaultSize = arrayOf(floatArrayOf(160f, 160f), floatArrayOf(330f, 160f), floatArrayOf(330f, 85f), floatArrayOf(330f, 330f), floatArrayOf(330f, 190f), floatArrayOf(330f, 190f))
    private const val MAX_BITMAP_PX = 1_100_000f   // keep well under the launcher's RemoteViews memory limit

    private val tfReg: Typeface = Typeface.DEFAULT
    private val tfLight: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val tfMed: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private const val INK = 0xFF111111.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val SOFT = 0xE6FFFFFF.toInt()
    private const val BLUE = 0xFFD2E8FF.toInt()

    /** 測試時打開：每次畫完都檢查有沒有字重疊、超出邊界、被截斷 */
    @Volatile var checking = false
    val problems = java.util.Collections.synchronizedList(mutableListOf<String>())

    // ---------------------------------------------------------------- drawing ops
    private sealed class Op {
        class T(val text: String, val x: Float, val base: Float, val size: Float, val tf: Typeface, val align: Paint.Align, val color: Int) : Op()
        class I(val res: Int, val r: RectF) : Op()
        class P(val r: RectF, val radius: Float, val color: Int) : Op()
    }

    // sizes are in dp and scaled up when drawn, so letter spacing must not be rounded to whole dp (tiny text would bunch up)
    private const val TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
    private val mp = TextPaint(TEXT_FLAGS).apply { hinting = Paint.HINTING_OFF }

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
        var size = start
        while (size > min && width(text, size, tf) > maxW) size = max(min, size * 0.97f)
        return size
    }

    private fun ellipsize(text: String, maxW: Float, size: Float, tf: Typeface): String {
        if (width(text, size, tf) <= maxW) return text
        mp.typeface = tf; mp.textSize = size
        return TextUtils.ellipsize(text, mp, maxW, TextUtils.TruncateAt.END).toString()
    }

    private class Builder {
        val ops = mutableListOf<Op>()
        var overflow = false
        val cut = mutableListOf<String>()
        fun text(t: String, x: Float, base: Float, size: Float, tf: Typeface, align: Paint.Align = Paint.Align.LEFT, color: Int = WHITE, maxW: Float = Float.MAX_VALUE) {
            val s = ellipsize(t, maxW + 0.1f, size, tf)
            if (s != t) cut.add(t)
            ops.add(Op.T(s, x, base, size, tf, align, color))
        }
        fun icon(res: Int, l: Float, t: Float, size: Float) = ops.add(Op.I(res, RectF(l, t, l + size, t + size)))
        fun panel(r: RectF, radius: Float, color: Int) = ops.add(Op.P(r, radius, color))
    }

    // ---------------------------------------------------------------- public
    // one at a time: the measuring paint and icon cache are shared, and updates can arrive from several threads
    @Synchronized
    fun render(ctx: Context, kind: Int, widthDp: Float, heightDp: Float, data: WData?, userScale: Float = 1f, info: ClearInfo? = null): Rendered {
        val w = if (widthDp > 40f) widthDp else defaultSize[kind][0]
        val h = if (heightDp > 30f) heightDp else defaultSize[kind][1]
        val density = ctx.resources.displayMetrics.density
        var pxPerDp = density
        if (w * h * pxPerDp * pxPerDp > MAX_BITMAP_PX) pxPerDp = sqrt(MAX_BITMAP_PX / (w * h))
        val bmp = Bitmap.createBitmap(max(1, (w * pxPerDp).toInt()), max(1, (h * pxPerDp).toInt()), Bitmap.Config.ARGB_8888)

        var clock = ClockMode.NONE
        val b: Builder = if (kind == KIND_CLEAR || kind == KIND_CLEAR_DARK) {
            clock = ClockMode.CLEAR
            clear(w, h, data, info, userScale, if (kind == KIND_CLEAR_DARK) tfMed else tfReg)   // black strokes look thinner: use a heavier weight
        } else if (data == null) emptyLayout(w, h) else {
            // shrink everything together until it fits
            fun layout(f: Float): Pair<Builder, ClockMode> = when (kind) {
                KIND_SMALL -> small(w, h, data, f) to ClockMode.NONE
                KIND_CLOCK -> clockLayout(w, h, data, f)
                KIND_HOURLY -> hourly(w, h, data, f) to ClockMode.NONE
                else -> large(w, h, data, f) to ClockMode.NONE
            }
            // start from the user's font-size choice; whatever does not fit is shrunk again
            var f = userScale
            var res = layout(f)
            while (res.first.overflow && f >= 0.4f) {
                f *= 0.92f
                res = layout(f)
            }
            clock = res.second
            res.first
        }
        if (checking) check(b, kind, w, h, clock)
        val dark = kind == KIND_CLEAR_DARK
        draw(ctx, Canvas(bmp), b, pxPerDp, if (dark) 0xB3FFFFFF.toInt() else if (kind == KIND_CLEAR) 0xE6000000.toInt() else 0x99000000.toInt(), dark)
        return Rendered(bmp, clock)
    }

    private fun check(b: Builder, kind: Int, w: Float, h: Float, clock: ClockMode) {
        val tag = "kind=$kind ${w.toInt()}x${h.toInt()}"
        b.cut.forEach { problems.add("$tag cut: $it") }
        val boxes = b.ops.mapNotNull { op ->
            when (op) {
                is Op.T -> {
                    val tw = width(op.text, op.size, op.tf)
                    val l = when (op.align) { Paint.Align.LEFT -> op.x; Paint.Align.RIGHT -> op.x - tw; else -> op.x - tw / 2 }
                    val digits = op.text.all { it.isDigit() || it == '-' || it == '°' }
                    op.text to RectF(l, op.base - op.size * (if (digits) 0.72f else 0.84f), l + tw, op.base + op.size * (if (digits) 0f else 0.08f))
                }
                is Op.I -> "icon" to RectF(op.r.left + op.r.width() * 0.08f, op.r.top + op.r.height() * 0.08f, op.r.right - op.r.width() * 0.08f, op.r.bottom - op.r.height() * 0.08f)
                else -> null
            }
        } + when (clock) {   // the part of the widget reserved for the system clock
            ClockMode.WIDE -> listOf("clock" to RectF(w * 0.05f, h * 0.14f, w * 0.49f, h * 0.84f))
            ClockMode.TALL -> listOf("clock" to RectF(w * 0.07f, h * 0.06f, w * 0.93f, h * 0.68f))
            ClockMode.CLEAR -> listOf("clock" to RectF(w * 0.03f, h * 0.285f, w * 0.61f, h * 0.585f), "date" to RectF(w * 0.03f, h * 0.60f, w * 0.61f, h * 0.72f))
            else -> emptyList()
        }
        for ((n, r) in boxes) if (r.left < 0f || r.top < 0f || r.right > w || r.bottom > h) problems.add("$tag outside: $n $r")
        for (i in boxes.indices) for (k in i + 1 until boxes.size) {
            val a = boxes[i].second; val c = boxes[k].second
            if (min(a.right, c.right) - max(a.left, c.left) > 0.7f && min(a.bottom, c.bottom) - max(a.top, c.top) > 0.7f)
                problems.add("$tag overlap: ${boxes[i].first} / ${boxes[k].first}")
        }
    }

    private fun draw(ctx: Context, c: Canvas, b: Builder, scale: Float, shadow: Int, dark: Boolean) {
        c.scale(scale, scale)
        val p = Paint(TEXT_FLAGS).apply { hinting = Paint.HINTING_OFF }
        val ip = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (op in b.ops) when (op) {
            is Op.T -> {
                p.typeface = op.tf; p.textSize = op.size; p.textAlign = op.align; p.color = if (dark) INK else op.color
                p.setShadowLayer(max(2f, op.size * 0.12f), 0f, if (dark) 0f else max(0.6f, op.size * 0.03f), shadow)
                c.drawText(op.text, op.x, op.base, p)
            }
            is Op.I -> icons(ctx, op.res, dark)?.let { c.drawBitmap(it, null, op.r, ip) }
            is Op.P -> { p.clearShadowLayer(); p.color = op.color; c.drawRoundRect(op.r, op.radius, op.radius, p) }
        }
    }

    private val iconCache = HashMap<Int, Bitmap>()
    private fun icons(ctx: Context, res: Int, dark: Boolean): Bitmap? = iconCache.getOrPut(if (dark) -res else res) {
        BitmapFactory.decodeResource(ctx.resources, res) ?: ctx.getDrawable(res)?.let { d ->   // small line icons are vectors: add a soft shadow
            val n = 96
            val shape = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            if (dark) d.mutate().setTint(INK)
            d.setBounds(6, 6, n - 6, n - 6); d.draw(Canvas(shape))
            val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val off = IntArray(2)
            val glow = shape.extractAlpha(Paint().apply { maskFilter = android.graphics.BlurMaskFilter(5f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, off)
            Canvas(out).apply {
                drawBitmap(glow, off[0].toFloat(), off[1] + (if (dark) 0f else 2f), Paint().apply { color = if (dark) 0xB3FFFFFF.toInt() else 0xB0000000.toInt() })
                drawBitmap(shape, 0f, 0f, null)
            }
            out
        } ?: return null
    }

    /** 縣市＋鄉鎮放得下就全寫；要縮很小才放得下時，只寫鄉鎮，字比較大 */
    private fun cityText(full: String, maxW: Float, start: Float, tf: Typeface): String =
        if (width(full, max(start * 0.75f, 7.5f), tf) <= maxW) full else full.substringAfterLast(' ')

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
            val iconS = min(h * 0.26f, w * 0.30f) * min(f, 1.1f)
            b.icon(d.icon, w - pad - iconS, pad, iconS)
            val cityMax = min(h * 0.105f * max(f, 0.8f), iconS * 0.6f)
            val city = cityText(d.city, innerW - iconS - pad * 0.4f, cityMax, tfMed)
            val cityS = fit(city, innerW - iconS - pad * 0.4f, cityMax, 6f, tfMed)
            b.text(city, pad, pad + ascent(cityS, tfMed), cityS, tfMed, maxW = innerW - iconS - pad * 0.4f)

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
            var ts = fit(d.temp, innerW, h * 0.40f * min(f, 1.25f), 10f, tfLight)
            ts = min(ts, avail / 0.80f)
            val tBase = top2 - h * 0.03f
            b.text(d.temp, pad - ts * 0.04f, tBase, ts, tfLight)
            if (ts < h * 0.24f || avail < 10f) b.overflow = true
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
            if (ts < h * 0.28f || iconS + lineH(cityS, tfMed) + (if (d.pop > 0) lineH(popS, tfReg) else 0f) > h - 2 * pad) b.overflow = true
        }
        return b
    }

    // ---------------------------------------------------------------- 時鐘
    // the clock itself sits in the proportional boxes of widget_base.xml; keep these fractions in step with it
    private fun clockLayout(w: Float, h: Float, d: WData, f: Float): Pair<Builder, ClockMode> {
        val b = Builder()
        val range = rangeText(d) + (if (d.pop > 0) " " + popText(d.pop) else "")
        if (w / h >= 1.7f) {
            val pad = min(w, h) * 0.09f
            val rightW = w - pad - w * 0.515f
            val rowH = h - 2 * pad
            val s2 = fit(d.cond, rightW, rowH * 0.135f * f, 6f, tfReg)
            val s3 = fit(range, rightW, rowH * 0.125f * f, 6f, tfReg)
            val city = cityText(d.city, rightW, rowH * 0.125f * f, tfMed)
            val s4 = fit(city, rightW, rowH * 0.125f * f, 6f, tfMed)
            val gap = rowH * 0.02f
            val topRowH = rowH - lineH(s2, tfReg) - lineH(s3, tfReg) - lineH(s4, tfMed) - 3 * gap
            val iconS = min(topRowH * 0.92f, rightW * 0.36f)
            val ts = fit(d.temp, rightW - iconS - pad * 0.3f, topRowH / 0.98f, 8f, tfLight)
            val mid = pad + topRowH / 2
            b.text(d.temp, w - pad, mid + ts * 0.36f, ts, tfLight, Paint.Align.RIGHT)
            b.icon(d.icon, w - pad - width(d.temp, ts, tfLight) - iconS - pad * 0.2f, mid - iconS / 2, iconS)
            var y = pad + topRowH + gap
            b.text(d.cond, w - pad, y + ascent(s2, tfReg), s2, tfReg, Paint.Align.RIGHT, maxW = rightW); y += lineH(s2, tfReg) + gap
            b.text(range, w - pad, y + ascent(s3, tfReg), s3, tfReg, Paint.Align.RIGHT, WHITE, rightW); y += lineH(s3, tfReg) + gap
            b.text(city, w - pad, y + ascent(s4, tfMed), s4, tfMed, Paint.Align.RIGHT, WHITE, rightW)
            if (topRowH < rowH * 0.36f) b.overflow = true
            return b to ClockMode.WIDE
        }
        // squarish: clock and date above, two weather lines below
        val top = h * 0.70f
        val area = h * 0.94f - top
        val x0 = w * 0.07f
        val iconS = min(area, w * 0.20f)
        b.icon(d.icon, x0, top + (area - iconS) / 2, iconS)
        val tx = x0 + iconS + w * 0.03f
        val tw = w * 0.93f - tx
        val l1 = "${d.temp} ${d.cond} ${d.city.substringAfterLast(' ')}"
        val s1 = fit(l1, tw, area * 0.40f * f, 5f, tfMed)
        val s2 = fit(range, tw, area * 0.38f * f, 6f, tfReg)
        val total = lineH(s1, tfMed) + lineH(s2, tfReg)
        if (total > area) b.overflow = true
        val y = top + (area - total) / 2
        b.text(l1, tx, y + ascent(s1, tfMed), s1, tfMed, maxW = tw)
        b.text(range, tx, y + lineH(s1, tfMed) + ascent(s2, tfReg), s2, tfReg, maxW = tw)
        return b to ClockMode.TALL
    }

    // ---------------------------------------------------------------- 透明時鐘
    // time and date are system clocks in widget_clear.xml (time 21–66 %, date 60–72 % of the height); keep in step with it
    private fun clear(w: Float, h: Float, d: WData?, info: ClearInfo?, f: Float, reg: Typeface): Builder {
        val b = Builder()
        val x0 = w * 0.03f
        val x1 = w * 0.97f
        val leftW = w * 0.60f
        val row = h * 0.12f                       // height of one text line
        val s0 = min(h * 0.086f * f, row / 1.18f)
        fun base(top: Float, s: Float, tf: Typeface) = top + (row - lineH(s, tf)) / 2 + ascent(s, tf)

        if (d != null) {
            val city = cityText(d.city, leftW, s0, tfMed)
            val cs = fit(city, leftW, s0, 5f, tfMed)
            b.text(city, x0, base(h * 0.01f, cs, tfMed), cs, tfMed, maxW = leftW)
        }
        if (info != null && info.holiday.isNotEmpty()) {
            val s = fit(info.holiday, leftW, s0 * 0.92f, 5f, reg)
            b.text(info.holiday, x0, base(h * 0.135f, s, reg), s, reg, maxW = leftW)
        }
        if (info != null && info.alarm.isNotEmpty()) {
            val maxW = w * 0.33f
            var s = s0
            while (s > 5f && width(info.alarm, s, reg) + s * 1.45f > maxW) s *= 0.97f
            val bl = base(h * 0.01f, s, reg)
            b.text(info.alarm, x1, bl, s, reg, Paint.Align.RIGHT)
            val i = s * 1.15f
            b.icon(R.drawable.ic_i_alarm, x1 - width(info.alarm, s, reg) - s * 1.4f, bl - s * 0.36f - i / 2, i)
        }

        val line = if (d == null) "點我更新天氣" else d.cond + (if (d.feels.isNotEmpty()) " 體感${d.feels}" else "") + (if (d.pop > 0) " " + popText(d.pop) else "")
        val ls = fit(line, leftW, s0, 5f, reg)
        b.text(line, x0, base(h * 0.735f, ls, reg), ls, reg, maxW = leftW)

        if (d != null) {
            // right column: icon, temperature, high over low
            val colW = w * 0.32f
            val cx = x1 - colW / 2
            val iconS = min(h * 0.44f, colW * 0.95f)
            b.icon(d.icon, cx - iconS / 2, h * 0.61f - iconS, iconS)
            var ts = min(h * 0.155f * f, h * 0.20f)
            fun side(t: Float) = max(width(d.hi, t * 0.52f, reg), width(d.lo, t * 0.52f, reg))
            while (ts > 8f && width(d.temp, ts, reg) + ts * 0.18f + side(ts) > colW) ts *= 0.97f
            val total = width(d.temp, ts, reg) + ts * 0.18f + side(ts)
            val left = cx - total / 2
            val mid = h * 0.735f
            b.text(d.temp, left, mid + ts * 0.36f, ts, reg)
            b.text(d.hi, left + total, mid - ts * 0.09f, ts * 0.52f, reg, Paint.Align.RIGHT)
            b.text(d.lo, left + total, mid + ts * 0.50f, ts * 0.52f, reg, Paint.Align.RIGHT)
        }

        // device line
        val items = if (info == null) emptyList() else listOf(R.drawable.ic_i_storage to info.storage, R.drawable.ic_i_memory to info.memory, R.drawable.ic_i_thermo to info.battery).filter { it.second.isNotEmpty() }
        if (items.isNotEmpty()) {
            var s = s0 * 0.88f
            fun len(t: Float) = items.sumOf { (width(it.second, t, reg) + t * 1.45f).toDouble() }.toFloat() + t * 0.8f * (items.size - 1)
            while (s > 5f && len(s) > x1 - x0) s *= 0.97f
            val bl = base(h * 0.865f, s, reg)
            var x = x0
            for ((ic, t) in items) {
                val i = s * 1.2f
                b.icon(ic, x, bl - s * 0.36f - i / 2, i)
                b.text(t, x + s * 1.45f, bl, s, reg)
                x += s * 1.45f + width(t, s, reg) + s * 0.8f
            }
        }
        return b
    }

    // ---------------------------------------------------------------- 逐時
    private fun hourly(w: Float, h: Float, d: WData, f: Float): Builder {
        val b = Builder()
        val pad = min(w, h) * 0.10f
        val leftW = min(w * 0.27f, h * 1.6f)
        var ts = fit(d.temp, leftW - pad, h * 0.46f * f, 9f, tfLight)
        val city = cityText(d.city, leftW - pad, h * 0.15f * f, tfMed)
        var cs = fit(city, leftW - pad, h * 0.15f * f, 6f, tfMed)
        val blockH = ts * 0.80f + h * 0.05f + lineH(cs, tfMed)
        if (blockH > h - 2 * pad) { val k = (h - 2 * pad) / blockH; ts *= k; cs *= k }
        val top = (h - (ts * 0.80f + h * 0.05f + lineH(cs, tfMed))) / 2
        b.text(d.temp, pad - ts * 0.04f, top + ts * 0.80f, ts, tfLight)
        b.text(city, pad, top + ts * 0.80f + h * 0.05f + ascent(cs, tfMed), cs, tfMed, color = SOFT, maxW = leftW - pad)

        val x0 = leftW + pad * 0.3f
        val avail = w - x0 - pad * 0.6f
        val n = (avail / (44f * max(f, 1f))).toInt().coerceIn(2, 6).coerceAtMost(d.hours.size)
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
        if (width(line, ls, tfReg) > textW) y = max(y, pad + iconS * 0.95f)   // long line: start below the icon
        b.text(line, pad, y + ascent(ls, tfReg), ls, tfReg, maxW = innerW); y += lineH(ls, tfReg)
        y = max(y, pad + iconS) + h * 0.025f

        // hourly strip
        val withDays = h >= 215f
        val stripH = if (withDays) h * 0.23f * f else h - pad - y
        val n = (innerW / (46f * max(f, 1f))).toInt().coerceIn(3, 6).coerceAtMost(d.hours.size)
        if (n > 0) {
            b.panel(RectF(pad, y, w - pad, y + stripH), min(14f, stripH * 0.18f), 0x40000000)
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
        if (!withDays) return b
        val remain = h - pad - y
        val rows = (remain / (max(17f, h * 0.064f) * f)).toInt().coerceIn(0, 5).coerceAtMost(d.days.size)
        if (rows < min(3, d.days.size)) b.overflow = true
        if (rows > 0) {
            b.panel(RectF(pad, y, w - pad, h - pad), min(14f, h * 0.04f), 0x40000000)
            val rh = remain / rows
            val inset = innerW * 0.035f
            val nameW = innerW * 0.22f
            val rs = min(rh * 0.56f, h * 0.05f * max(f, 1f))
            val di = min(rh * 0.92f, rs * 1.8f)
            for (i in 0 until rows) {
                val day = d.days[i]
                val cyRow = y + rh * i + rh / 2
                val base = cyRow + (ascent(rs, tfReg) - descent(rs, tfReg)) / 2
                val ns = fit(day.name, nameW, rs, 6f, tfReg)
                b.text(day.name, pad + inset, base, ns, tfReg, maxW = nameW)
                b.icon(day.icon, pad + inset + nameW, cyRow - di / 2, di)
                val range = "${day.lo} / ${day.hi}"
                val rgs = fit(range, innerW * 0.34f, rs, 6f, tfReg)
                b.text(range, w - pad - inset, base, rgs, tfReg, Paint.Align.RIGHT, maxW = innerW * 0.34f)
                if (day.pop > 0) {
                    val pw = innerW * 0.95f - 2 * inset - nameW - di - innerW * 0.34f
                    val ps = fit("☂${day.pop}%", pw, rs * 0.9f, 6f, tfReg)
                    b.text("☂${day.pop}%", pad + inset + nameW + di + innerW * 0.03f, base, ps, tfReg, color = BLUE, maxW = pw)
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
        feels = "-12°",
    )
}
