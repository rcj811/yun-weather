package tw.rcj811.yunweather.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.Astro
import tw.rcj811.yunweather.data.City
import tw.rcj811.yunweather.data.Daily
import tw.rcj811.yunweather.data.Hourly
import tw.rcj811.yunweather.data.Insights
import tw.rcj811.yunweather.data.Insights.Level
import tw.rcj811.yunweather.data.Marine
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherInfo
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

internal val TextMain = Color.White.copy(alpha = 0.92f)
internal val TextSoft = Color.White.copy(alpha = 0.70f)
internal val TextFaint = Color.White.copy(alpha = 0.52f)
internal val Amber = Color(0xFFFFC857)
internal val Rain = Color(0xFF8EC5FF)

internal fun levelColor(l: Level) = when (l) { Level.GOOD -> Color(0xFF6BD88F); Level.OK -> Color(0xFFFFC857); Level.BAD -> Color(0xFFFF7B72) }
internal val clothesIcons = intArrayOf(R.drawable.ic_c_0, R.drawable.ic_c_1, R.drawable.ic_c_2, R.drawable.ic_c_3)
private val openUrl = { c: android.content.Context, u: String -> runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

@Composable
internal fun Dot(l: Level) = Box(Modifier.size(9.dp).clip(CircleShape).background(levelColor(l)))

@Composable
internal fun LinkText(text: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Rain, fontSize = 14.sp)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Rain, modifier = Modifier.size(18.dp))
    }
}

/** 幾段短文字：放不下時整段換行，不會把詞拆開 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun Pieces(items: List<String>, color: Color, size: Int) =
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEach { Text(it, color = color, fontSize = size.sp, maxLines = 1, softWrap = false) }
    }

/** 直條圖：每小時一根，數字寫在下面，可左右滑動 */
@Composable
internal fun HourBars(hs: List<Hourly>, offset: Int, color: Color, max: Double, value: (Hourly) -> Double, label: (Hourly) -> String) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        hs.forEachIndexed { i, h ->
            Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, offset), color = if (i == 0) Amber else TextSoft, fontSize = 12.sp, maxLines = 1, softWrap = false)
                Canvas(Modifier.padding(vertical = 6.dp).width(10.dp).height(72.dp)) {
                    val r = CornerRadius(size.width / 2)
                    drawRoundRect(Color.White.copy(alpha = 0.10f), cornerRadius = r)
                    val f = (value(h) / max).coerceIn(0.0, 1.0).toFloat()
                    val bh = (size.height * f).coerceAtLeast(size.width)
                    drawRoundRect(color.copy(alpha = if (f > 0.02f) 1f else 0.4f), Offset(0f, size.height - bh), Size(size.width, bh), r)
                }
                Text(label(h), color = TextMain, fontSize = 13.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** 曲線圖：標出最高和最低，下面是時間 */
@Composable
internal fun LineChart(
    values: List<Double>, xLabels: List<String>, color: Color, height: Int = 120, second: List<Double>? = null, secondColor: Color = Amber,
    minRange: Double = 1.0, floorZero: Boolean = false, fmt: (Double) -> String,
) {
    if (values.size < 2) return
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height((height + 34).dp)) {
        val every = values + (second ?: emptyList())
        var lo = if (floorZero) 0.0 else every.min()
        var hi = every.max()
        if (hi - lo < minRange) { val m = (hi + lo) / 2; if (floorZero) hi = minRange else { lo = m - minRange / 2; hi = m + minRange / 2 } }
        val side = 16.dp.toPx(); val top = 26.dp.toPx(); val bottom = size.height - 42.dp.toPx()
        val step = (size.width - 2 * side) / (values.size - 1)
        fun pt(i: Int, v: Double) = Offset(side + step * i, (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat())
        for (k in 0..2) { val y = top + (bottom - top) * k / 2; drawLine(Color.White.copy(alpha = 0.08f), Offset(side, y), Offset(size.width - side, y), 1.dp.toPx()) }
        fun curve(vs: List<Double>) = Path().apply {
            vs.forEachIndexed { i, v ->
                val p = pt(i, v)
                if (i == 0) moveTo(p.x, p.y) else { val q = pt(i - 1, vs[i - 1]); val mx = (p.x + q.x) / 2; cubicTo(mx, q.y, mx, p.y, p.x, p.y) }
            }
        }
        val main = curve(values)
        val fill = Path().apply { addPath(main); lineTo(side + step * (values.size - 1), bottom); lineTo(side, bottom); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent), top, bottom))
        second?.let { drawPath(curve(it), secondColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
        drawPath(main, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        fun mark(vs: List<Double>, i: Int, c: Color, above: Boolean) {
            val p = pt(i, vs[i])
            drawCircle(c, 4.dp.toPx(), p); drawCircle(Color.White, 2.dp.toPx(), p)
            val l = measurer.measure(fmt(vs[i]), TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium))
            val y = if (above) p.y - l.size.height - 5.dp.toPx() else p.y + 5.dp.toPx()
            drawText(l, topLeft = Offset((p.x - l.size.width / 2).coerceIn(0f, size.width - l.size.width), y))
        }
        val iMax = values.indices.maxByOrNull { values[it] }!!; val iMin = values.indices.minByOrNull { values[it] }!!
        if (second == null) { mark(values, iMax, color, true); if (iMin != iMax && !floorZero) mark(values, iMin, color, false) }
        else { mark(second, second.indices.maxByOrNull { second[it] }!!, secondColor, true); mark(values, iMin, color, false) }
        var lastRight = -100f
        xLabels.forEachIndexed { i, t ->
            if (t.isEmpty()) return@forEachIndexed
            val l = measurer.measure(t, TextStyle(color = TextFaint, fontSize = 11.sp))
            val x = (side + step * i - l.size.width / 2).coerceIn(0f, size.width - l.size.width)
            if (x > lastRight + 4.dp.toPx()) { drawText(l, topLeft = Offset(x, size.height - l.size.height)); lastRight = x + l.size.width }
        }
    }
}

internal fun hourTicks(hs: List<Hourly>, offset: Int, every: Int = 3) = hs.mapIndexed { i, h -> if (i % every == 0) "${Insights.hour(h.time, offset)}時" else "" }

// ------------------------------------------------------------------ 今天頁的卡片

@Composable
internal fun TomorrowCard(w: Weather, onDay: (Int) -> Unit) {
    val d = w.daily.getOrNull(1) ?: return
    GlassCard(Modifier.fillMaxWidth().clickable { onDay(1) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(WeatherInfo.icon(d.code, true)), null, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("明天的天氣", color = Amber, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Pieces(listOf(WeatherInfo.text(d.code), "${WeatherInfo.deg(d.tMin)} / ${WeatherInfo.deg(d.tMax)}", "降雨 ${d.pop}%"), TextMain, 15)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "看明天", tint = TextSoft)
        }
    }
}

@Composable
internal fun RainCard(w: Weather, hs: List<Hourly>) = GlassCard(Modifier.fillMaxWidth(), title = "降雨機率・未來 24 小時") {
    val top = hs.maxByOrNull { it.pop } ?: return@GlassCard
    val mm = hs.sumOf { it.precip }
    Text(
        if (top.pop < 20) "接下來不太會下雨，最高只有 ${top.pop}%。"
        else "最高 ${top.pop}%，在 ${WeatherInfo.hourLabel(top.time, w.utcOffset)}左右" + (if (mm >= 0.5) "，預估共 ${String.format("%.1f", mm)} 毫米。" else "。"),
        color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(bottom = 12.dp),
    )
    HourBars(hs, w.utcOffset, Rain, 100.0, { it.pop.toDouble() }) { "${it.pop}%" }
}

@Composable
internal fun CloudCard(w: Weather, hs: List<Hourly>) = GlassCard(Modifier.fillMaxWidth(), title = "雲量・未來 24 小時") {
    val clear = hs.count { it.cloud < 35 }
    Text(
        when { clear == 0 -> "雲層偏多，不太有放晴的時候。"; clear >= hs.size - 2 -> "大多時候天空晴朗。"; else -> "約有 $clear 小時天空比較晴朗。" },
        color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(bottom = 12.dp),
    )
    HourBars(hs, w.utcOffset, Color(0xFFB9C4D3), 100.0, { it.cloud.toDouble() }) { "${it.cloud}%" }
}

@Composable
internal fun ActivityCard(list: List<Insights.Verdict>, title: String) {
    if (list.isEmpty()) return
    GlassCard(Modifier.fillMaxWidth(), title = title) {
        list.forEachIndexed { i, v ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(v.name, color = TextMain, fontSize = 16.sp, modifier = Modifier.weight(0.42f))
                Row(Modifier.weight(0.58f), verticalAlignment = Alignment.CenterVertically) {
                    Dot(v.level)
                    Text(v.reason, color = TextSoft, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
internal fun ClothesCard(low: Double, high: Double) = GlassCard(Modifier.fillMaxWidth(), title = "穿什麼") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(clothesIcons[Insights.clothesLevel(low, high)]), null, tint = Amber, modifier = Modifier.size(40.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(Insights.clothes(low, high), color = TextMain, fontSize = 16.sp, lineHeight = 22.sp)
            Text("體感 ${WeatherInfo.deg(low)}～${WeatherInfo.deg(high)}", color = TextSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
internal fun ComfortCard(w: Weather) = GlassCard(Modifier.fillMaxWidth(), title = "舒適度") {
    val (l, t) = Insights.comfort(w.current.feels, w.current.humidity, w.dewPoint)
    Row(verticalAlignment = Alignment.CenterVertically) { Dot(l); Text(t, color = TextMain, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp)) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        listOf("體感溫度" to WeatherInfo.deg(w.current.feels), "濕度" to "${w.current.humidity}%", "露點" to WeatherInfo.deg(w.dewPoint)).forEach { (n, v) ->
            Column(Modifier.weight(1f)) { Text(n, color = TextFaint, fontSize = 12.sp); Text(v, color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Light) }
        }
    }
}

@Composable
internal fun UvCard(w: Weather, hs: List<Hourly>, title: String = "紫外線・未來 24 小時") {
    if (hs.size < 2) return
    val top = hs.maxByOrNull { it.uv }!!
    GlassCard(Modifier.fillMaxWidth(), title = title) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${top.uv.roundToInt()}", color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.Light)
            Text("  " + WeatherInfo.uvLevel(top.uv) + if (top.uv >= 1) "，最強在 ${WeatherInfo.hourLabel(top.time, w.utcOffset)}" else "", color = TextSoft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 5.dp))
        }
        Text(Insights.uvAdvice(top.uv), color = TextSoft, fontSize = 14.sp)
        LineChart(hs.map { it.uv }, hourTicks(hs, w.utcOffset, if (hs.size > 14) 4 else 3), Color(0xFFB79CFF), 90, minRange = 3.0, floorZero = true) { "${it.roundToInt()}" }
    }
}

@Composable
internal fun WindChartCard(w: Weather, hs: List<Hourly>, title: String) {
    if (hs.size < 2) return
    GlassCard(Modifier.fillMaxWidth(), title = title) {
        val a = WeatherInfo.windDirName(hs.first().wd); val b = WeatherInfo.windDirName(hs.last().wd)
        Text(if (a == b) "整段時間多為${a}風。" else "一開始是${a}風，之後轉${b}風。", color = TextMain, fontSize = 15.sp)
        LineChart(hs.map { it.ws }, hourTicks(hs, w.utcOffset), Rain, 110, second = hs.map { it.wg }, minRange = 10.0, floorZero = true) { "${it.roundToInt()}" }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Rain)); Text(" 風速　", color = TextSoft, fontSize = 12.sp)
            Box(Modifier.size(10.dp).clip(CircleShape).background(Amber)); Text(" 陣風（公里/時）", color = TextSoft, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun PressureCard(w: Weather) {
    val now = System.currentTimeMillis() / 1000
    val hs = w.all.filter { it.time > now - 7 * 3600 && it.time <= now + 12 * 3600 }
    if (hs.size < 4) return
    val i = hs.indexOfLast { it.time <= now }.coerceAtLeast(0)
    val before = hs[(i - 3).coerceAtLeast(0)].p
    val diff = hs[i].p - before
    GlassCard(Modifier.fillMaxWidth(), title = "氣壓") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${w.current.pressure.roundToInt()}", color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.Light)
            Text(" 百帕", color = TextSoft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 5.dp))
        }
        Text(
            when { abs(diff) < 0.8 -> "近 3 小時大致持平"; diff > 0 -> "↑ 近 3 小時上升 ${String.format("%.1f", diff)}，天氣較穩定"; else -> "↓ 近 3 小時下降 ${String.format("%.1f", -diff)}，天氣可能轉變" },
            color = TextSoft, fontSize = 14.sp,
        )
        LineChart(hs.map { it.p }, hourTicks(hs, w.utcOffset), Color(0xFF8FD8C8), 90, minRange = 6.0) { "${it.roundToInt()}" }
    }
}

@Composable
internal fun DrivingCard(w: Weather, hs: List<Hourly>) {
    if (hs.isEmpty()) return
    val r = hs.map { Insights.drive(it) }
    val worst = r.maxByOrNull { it.first.ordinal }!!
    val i = r.indexOf(worst)
    GlassCard(Modifier.fillMaxWidth(), title = "開車騎車・未來 8 小時") {
        Text(
            if (worst.first == Level.GOOD) "路況條件良好，放心出門。" else "${WeatherInfo.hourLabel(hs[i].time, w.utcOffset)}要留意：${worst.second}。",
            color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            hs.forEachIndexed { k, h ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Dot(r[k].first)
                    Text("${Insights.hour(h.time, w.utcOffset)}", color = TextSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        val vis = hs.minOf { it.vis } / 1000
        Spacer(Modifier.height(10.dp))
        Pieces(listOf("能見度最低 ${if (vis >= 10) "10 公里以上" else String.format("%.1f 公里", vis)}", "降雨機率最高 ${hs.maxOf { it.pop }}%"), TextSoft, 13)
    }
}

@Composable
internal fun PhotoCard(w: Weather, city: City, d: Daily) {
    val s = Insights.dayStart(d.date, w.utcOffset)
    val t = remember(s, city.id) {
        fun a(h: Double, up: Boolean) = Astro.sunAt(s, city.lat, city.lon, h, up)?.let { WeatherInfo.hhmm(it, w.utcOffset) } ?: "--"
        listOf(
            "早上" to listOf("藍色時刻" to "${a(-8.0, true)}－${a(-4.0, true)}", "日出" to WeatherInfo.hhmm(d.sunrise, w.utcOffset), "黃金時刻" to "${a(-4.0, true)}－${a(6.0, true)}"),
            "傍晚" to listOf("黃金時刻" to "${a(6.0, false)}－${a(-4.0, false)}", "日落" to WeatherInfo.hhmm(d.sunset, w.utcOffset), "藍色時刻" to "${a(-4.0, false)}－${a(-8.0, false)}"),
        )
    }
    GlassCard(Modifier.fillMaxWidth(), title = "拍照好時段") {
        Text("黃金時刻光線柔和偏暖，藍色時刻天空是深藍色，適合拍夜景。", color = TextFaint, fontSize = 12.sp, lineHeight = 17.sp)
        t.forEach { (n, rows) ->
            Text(n, color = Amber, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            rows.forEach { (k, v) -> Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) { Text(k, color = TextSoft, fontSize = 15.sp, modifier = Modifier.weight(1f)); Text(v, color = TextMain, fontSize = 15.sp) } }
        }
    }
}

@Composable
internal fun MarineCard(m: Marine, offset: Int) = GlassCard(Modifier.fillMaxWidth(), title = "海況・${m.place}") {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(String.format("%.1f", m.wave), color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.Light)
        Text(" 公尺　${Insights.waveText(m.wave)}", color = TextSoft, fontSize = 15.sp, modifier = Modifier.padding(bottom = 5.dp))
    }
    Pieces(listOfNotNull("24 小時內最高 ${String.format("%.1f", m.waveMax)} 公尺", "週期 ${m.period.roundToInt()} 秒", if (m.sst > 0) "海溫 ${WeatherInfo.deg(m.sst)}" else null), TextSoft, 14)
    val now = System.currentTimeMillis() / 1000
    val t = m.tide.filter { it.first in (now - 3600)..(now + 25 * 3600) }
    if (t.size > 4) {
        val turns = (1 until t.size - 1).mapNotNull { i ->
            val (a, b, c) = Triple(t[i - 1].second, t[i].second, t[i + 1].second)
            when { b > a && b >= c -> "滿潮" to t[i].first; b < a && b <= c -> "乾潮" to t[i].first; else -> null }
        }
        Text("潮汐", color = TextFaint, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        LineChart(t.map { it.second }, t.mapIndexed { i, p -> if (i % 4 == 0) "${Insights.hour(p.first, offset)}時" else "" }, Color(0xFF6FC3E8), 90) { String.format("%.1f", it) }
        Pieces(turns.map { "${it.first} 約 ${WeatherInfo.hourLabel(it.second, offset)}" }, TextMain, 14)
    }
    Text("電腦模式推估，僅供參考；出海或下水請以中央氣象署公告為準。", color = TextFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
}

// ------------------------------------------------------------------ 雷達

private object Radar {
    private val fmt = SimpleDateFormat("yyyyMMddHHmm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Taipei") }
    private val cache = java.util.Collections.synchronizedMap(LinkedHashMap<String, ImageBitmap>())
    var latest: Long = 0L

    private fun load(url: String): ImageBitmap? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000
        c.setRequestProperty("User-Agent", "YunWeather-Android")
        try { if (c.responseCode == 200) c.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap() else null } finally { c.disconnect() }
    }.getOrNull()

    suspend fun at(sec: Long): ImageBitmap? = withContext(Dispatchers.IO) {
        val k = fmt.format(Date(sec * 1000))
        cache[k] ?: load("https://www.cwa.gov.tw/Data/radar/CV1_TW_1000_$k.png")?.also { cache[k] = it; while (cache.size > 8) cache.remove(cache.keys.first()) }
    }

    /** 最新一張：圖大約晚 5～15 分鐘才會公布，往前找 */
    suspend fun newest(): Pair<Long, ImageBitmap>? {
        val base = System.currentTimeMillis() / 1000 / 600 * 600
        for (k in 0..5) at(base - k * 600)?.let { latest = base - k * 600; return latest to it }
        return null
    }
}

@Composable
internal fun RadarCard() {
    val ctx = LocalContext.current
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    var time by remember { mutableStateOf(0L) }
    var failed by remember { mutableStateOf(false) }
    var play by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { val r = Radar.newest(); if (r != null) { time = r.first; img = r.second } else failed = true }
    LaunchedEffect(play) {
        if (play == 0 || Radar.latest == 0L) return@LaunchedEffect
        loading = true
        val end = Radar.latest
        val frames = (6 downTo 0).mapNotNull { k -> val t = end - k * 1800L; Radar.at(t)?.let { t to it } }
        loading = false
        repeat(2) { frames.forEach { (t, b) -> time = t; img = b; delay(if (t == end) 1300 else 550) } }
    }
    GlassCard(Modifier.fillMaxWidth(), title = "雷達回波（哪裡正在下雨）") {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).clickable(enabled = img != null) { full = true }, contentAlignment = Alignment.Center) {
            img?.let { Image(it, "雷達回波圖", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                ?: Text(if (failed) "目前讀不到雷達圖，請稍後再試" else "讀取雷達圖…", color = TextSoft, fontSize = 14.sp)
        }
        if (img != null) Text("藍、綠是小雨，黃、橘是中到大雨，紅、紫是很大的雨。點圖可以放大。", color = TextFaint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (img != null) LinkText(if (loading) "讀取中…" else "播放近 3 小時") { if (!loading) play++ } else Spacer(Modifier)
            LinkText("颱風消息") { openUrl(ctx, "https://www.cwa.gov.tw/V8/C/P/Typhoon/TY_NEWS.html") }
        }
        Text("圖片來源：中央氣象署", color = TextFaint, fontSize = 11.sp)
    }
    if (full) img?.let { b ->
        Dialog({ full = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            var z by remember { mutableFloatStateOf(1f) }
            var off by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    z = (z * zoom).coerceIn(1f, 6f)
                    val m = size.width * (z - 1) / 2
                    off = Offset((off.x + pan.x).coerceIn(-m, m), (off.y + pan.y).coerceIn(-m, m))
                }
            }, contentAlignment = Alignment.Center) {
                Image(b, "雷達回波圖", Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = z; scaleY = z; translationX = off.x; translationY = off.y })
                IconButton({ full = false }, Modifier.align(Alignment.TopEnd).padding(16.dp)) { Icon(Icons.Filled.Close, "關閉", tint = Color.White) }
                Text("兩指可以放大", color = TextSoft, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.BottomCenter).padding(32.dp))
            }
        }
    }
}
