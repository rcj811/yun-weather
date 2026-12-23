@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tw.rcj811.yunweather.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.rcj811.yunweather.BuildConfig
import tw.rcj811.yunweather.data.Astro
import tw.rcj811.yunweather.data.City
import tw.rcj811.yunweather.data.Daily
import tw.rcj811.yunweather.data.Insights
import tw.rcj811.yunweather.data.Scene
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val Soft = Color.White.copy(alpha = 0.68f)
private val Faint = Color.White.copy(alpha = 0.45f)
private val RainBlue = Color(0xFF8EC5FF)
private val MaxCard = 760.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CityPage(
    city: City,
    weather: Weather?,
    scene: Scene,
    code: Int,
    animate: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onDay: (Int) -> Unit,
    onScrolled: (Boolean) -> Unit,
) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scrolled by remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 300 } }
    androidx.compose.runtime.LaunchedEffect(scrolled) { onScrolled(scrolled) }
    val bg = Color(scene.bg)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, horizontalAlignment = Alignment.CenterHorizontally, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = bottomSpace())) {
            item { Hero(city, weather, scene, code, animate, bg) }
            if (weather == null) {
                item {
                    Text(
                        if (refreshing) "正在取得天氣資料…" else "尚無資料，往下拉重新整理",
                        color = Soft, modifier = Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center,
                    )
                }
            } else {
                val now24 = Insights.fromNow(weather, 24)
                val full = now24.size > 12      // data saved by an older version has no hourly details until the next refresh
                item { SummaryCard(weather) }
                item { TomorrowCard(weather, onDay) }
                item { DailyCard(weather, onDay) }
                item { HourlyCard(weather) }
                if (full) {
                    item { RainCard(weather, now24) }
                    item {
                        val day = now24.filter { Insights.hour(it.time, weather.utcOffset) in 7..18 }.let { d -> d.filter { it.time < d.first().time + 12 * 3600 } }
                        val night = now24.filter { Insights.hour(it.time, weather.utcOffset) in 19..23 }.take(5)
                        val tomorrow = day.isNotEmpty() && Insights.dayStart(day.first().time, weather.utcOffset) > Insights.dayStart(now24.first().time, weather.utcOffset)
                        ActivityCard(Insights.activities(day, night, (weather.daily.getOrNull(if (tomorrow) 2 else 1)?.pop ?: 0) >= 60), if (tomorrow) "明天白天適合做什麼" else "今天適合做什麼")
                    }
                    item { ClothesCard(now24.take(14).minOf { it.feels }, now24.take(14).maxOf { it.feels }) }
                    item { ComfortCard(weather) }
                    item { UvCard(weather, now24) }
                    item { WindCard(weather) }
                    item { WindChartCard(weather, now24.take(13), "風・未來 12 小時") }
                    item { DrivingCard(weather, now24.take(8)) }
                    item { CloudCard(weather, now24) }
                    item { PressureCard(weather) }
                } else {
                    item { DetailsGrid(weather) }
                    item { WindCard(weather) }
                }
                weather.air?.let { a -> item { AqiCard(a.aqi, a.pm25, a.pm10) } }
                weather.today?.let { d ->
                    item { SunMoonCard(weather, city, d, Color(scene.accent)) }
                    item { PhotoCard(weather, city, d) }
                }
                item { RadarCard() }
                weather.marine?.let { m -> item { MarineCard(m, weather.utcOffset) } }
                item {
                    Text(
                        "資料來源 Open-Meteo　更新於 ${WeatherInfo.hhmm(weather.fetchedAt / 1000, weather.utcOffset)}　云天氣 v${BuildConfig.VERSION_NAME}",
                        color = Faint, fontSize = 11.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Hero(city: City, w: Weather?, scene: Scene, code: Int, animate: Boolean, bg: Color) {
    val h = (LocalConfiguration.current.screenHeightDp * 0.66f).dp
    Box(Modifier.fillMaxWidth().height(h)) {
        SceneView(scene, code, animate, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.30f), 0.18f to Color.Transparent,
                    0.55f to Color.Transparent, 0.82f to bg.copy(alpha = 0.55f), 1f to bg,
                )
            )
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, end = 24.dp, bottom = 12.dp)) {
            val shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 12f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (city.isGps) Icon(Icons.Filled.LocationOn, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(city.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium, style = TextStyle(shadow = shadow))
            }
            if (w != null) {
                // the big icon and the big word say what the weather is before anything is read
                val forced = scene != WeatherInfo.scene(w)      // only in screenshots of a chosen scene
                val icon = if (!forced) WeatherInfo.iconNow(w) else if (scene == Scene.TYPHOON) tw.rcj811.yunweather.R.drawable.ic_w_typhoon else WeatherInfo.icon(code, !scene.night)
                val bob = if (animate) rememberInfiniteTransition(label = "icon").animateFloat(
                    -3f, 3f, infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse), label = "bob",
                ) else null
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        WeatherInfo.deg(w.current.temp), color = Color.White, fontSize = 104.sp, fontWeight = FontWeight.ExtraLight, maxLines = 1, softWrap = false,
                        style = TextStyle(shadow = shadow), modifier = Modifier.offset(x = (-4).dp),
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Image(painterResource(icon), WeatherInfo.conditionText(w), Modifier.size(132.dp).graphicsLayer { translationY = (bob?.value ?: 0f) * density })
                    }
                }
                val d = w.today
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.Center) {
                    Text(
                        if (!forced) WeatherInfo.conditionText(w) else if (scene == Scene.TYPHOON) "颱風／強風" else WeatherInfo.text(code),
                        color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = TextStyle(shadow = shadow),
                    )
                    if (d != null) Text(
                        "↑${WeatherInfo.deg(d.tMax)}  ↓${WeatherInfo.deg(d.tMin)}", color = Color.White, fontSize = 20.sp, maxLines = 1, softWrap = false,
                        style = TextStyle(shadow = shadow), modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                // each item stays in one piece; with a large system font whole items move to the next line
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    listOf("體感 ${WeatherInfo.deg(w.current.feels)}", "濕度 ${w.current.humidity}%", "降雨 ${d?.pop ?: 0}%").forEach {
                        Text(it, color = Color.White.copy(alpha = 0.88f), fontSize = 14.sp, softWrap = false, maxLines = 1, style = TextStyle(shadow = shadow))
                    }
                }
            }
        }
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.widthIn(max = MaxCard).then(modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.065f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        if (title != null) Text(title, color = Faint, fontSize = 13.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 10.dp))
        content()
    }
}

@Composable
private fun SummaryCard(w: Weather) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text(WeatherInfo.summary(w), color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 23.sp)
    }
}

@Composable
private fun HourlyCard(w: Weather) {
    val items = w.hourly.take(25)
    if (items.isEmpty()) return
    val itemW = 58.dp
    val measurer = rememberTextMeasurer()
    GlassCard(Modifier.fillMaxWidth(), title = "逐時預報") {
        Text("曲線是每小時氣溫，藍色百分比是降雨機率。可左右滑動看 24 小時。", color = Faint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                val minT = items.minOf { it.temp }
                val maxT = items.maxOf { it.temp }
                Canvas(Modifier.width(itemW * items.size).height(64.dp)) {
                    val step = size.width / items.size
                    val top = 26.dp.toPx()
                    val bottom = size.height - 8.dp.toPx()
                    fun yOf(t: Double) = if (maxT - minT < 0.1) (top + bottom) / 2 else (bottom - (t - minT) / (maxT - minT) * (bottom - top)).toFloat()
                    val pts = items.mapIndexed { i, h -> Offset(step * i + step / 2, yOf(h.temp)) }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) {
                            val p0 = pts[i - 1]; val p1 = pts[i]
                            val mx = (p0.x + p1.x) / 2
                            cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
                        }
                    }
                    val fill = Path().apply {
                        addPath(path); lineTo(pts.last().x, size.height); lineTo(pts.first().x, size.height); close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(Color(0x55FFC857), Color.Transparent), top, size.height))
                    drawPath(path, Color(0xFFFFD27A), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                    pts.forEachIndexed { i, p ->
                        drawCircle(Color.White, 3.dp.toPx(), p)
                        val label = measurer.measure(WeatherInfo.deg(items[i].temp), TextStyle(color = Color.White, fontSize = 13.sp))
                        drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y - label.size.height - 4.dp.toPx()))
                    }
                }
                Row {
                    items.forEachIndexed { i, h ->
                        Column(Modifier.width(itemW), horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(painterResource(WeatherInfo.icon(h.code, h.isDay)), null, Modifier.size(32.dp))
                            Text(if (h.pop >= 10) "${h.pop}%" else " ", color = RainBlue, fontSize = 11.sp)
                            Text(if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), color = Soft, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun tempColor(t: Double): Color = when {
    t < 10 -> Color(0xFF6FB6FF)
    t < 18 -> Color(0xFF7FD6C9)
    t < 24 -> Color(0xFFB9E07A)
    t < 29 -> Color(0xFFFFD25E)
    t < 33 -> Color(0xFFFF9C4A)
    else -> Color(0xFFFF6150)
}

@Composable
private fun DailyCard(w: Weather, onDay: (Int) -> Unit) {
    val days = w.daily.take(7)
    if (days.isEmpty()) return
    val lo = days.minOf { it.tMin }
    val hi = days.maxOf { it.tMax }
    GlassCard(Modifier.fillMaxWidth(), title = "未來 7 天") {
        Text(Insights.weekOutlook(days, w.utcOffset), color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(bottom = 10.dp))
        Text("點一天可以看詳細。色條代表當天氣溫範圍：左端是最低溫、右端是最高溫，條越長溫差越大；白點是現在的氣溫。", color = Faint, fontSize = 12.sp, lineHeight = 17.sp)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("日期", color = Faint, fontSize = 11.sp, modifier = Modifier.width(48.dp))
            Text("天氣", color = Faint, fontSize = 11.sp, modifier = Modifier.width(30.dp))
            Text("降雨", color = Faint, fontSize = 11.sp, modifier = Modifier.width(40.dp).padding(start = 6.dp))
            Text("最低", color = Faint, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.width(34.dp))
            Text("氣溫範圍", color = Faint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("最高", color = Faint, fontSize = 11.sp, modifier = Modifier.width(34.dp))
        }
        days.forEachIndexed { i, d ->
            Row(Modifier.fillMaxWidth().clickable { onDay(i) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(48.dp)) {
                    Text(WeatherInfo.dayLabel(i, d.date, w.utcOffset), color = Color.White, fontSize = 15.sp)
                    Text(WeatherInfo.dateLabel(d.date, w.utcOffset), color = Faint, fontSize = 11.sp)
                }
                Image(painterResource(WeatherInfo.icon(d.code, true)), null, Modifier.size(30.dp))
                Text(if (d.pop >= 10) "${d.pop}%" else "", color = RainBlue, fontSize = 12.sp, modifier = Modifier.width(40.dp).padding(start = 6.dp))
                Text(WeatherInfo.deg(d.tMin), color = Soft, fontSize = 15.sp, textAlign = TextAlign.End, modifier = Modifier.width(34.dp))
                Canvas(Modifier.weight(1f).height(6.dp).padding(horizontal = 10.dp)) {
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(Color.White.copy(alpha = 0.12f), cornerRadius = r)
                    val range = (hi - lo).coerceAtLeast(1.0)
                    val x0 = ((d.tMin - lo) / range * size.width).toFloat()
                    val x1 = ((d.tMax - lo) / range * size.width).toFloat()
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(tempColor(d.tMin), tempColor(d.tMax)), x0, x1.coerceAtLeast(x0 + 1)),
                        topLeft = Offset(x0, 0f), size = Size((x1 - x0).coerceAtLeast(size.height), size.height), cornerRadius = r,
                    )
                    if (i == 0) {
                        val cx = ((w.current.temp - lo) / range * size.width).toFloat().coerceIn(0f, size.width)
                        drawCircle(Color.White, size.height * 0.9f, Offset(cx, size.height / 2))
                    }
                }
                Text(WeatherInfo.deg(d.tMax), color = Color.White, fontSize = 15.sp, modifier = Modifier.width(34.dp))
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, sub: String, modifier: Modifier) {
    GlassCard(modifier, title = title) {
        Text(value, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light)
        Text(sub, color = Soft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun DetailsGrid(w: Weather) {
    val c = w.current
    val feelsSub = when {
        c.feels > c.temp + 1.5 -> "濕熱，感覺比實際熱"
        c.feels < c.temp - 1.5 -> "有風，感覺比實際冷"
        else -> "與實際溫度相近"
    }
    val visSub = when {
        w.visibilityKm >= 10 -> "視野良好"
        w.visibilityKm >= 4 -> "視野普通"
        else -> "視線不佳，行車小心"
    }
    val pSub = when {
        c.pressure < 1005 -> "偏低，天氣易不穩"
        c.pressure > 1020 -> "偏高，天氣較穩定"
        else -> "正常"
    }
    Column(Modifier.widthIn(max = MaxCard).padding(horizontal = 10.dp)) {
        Row {
            Tile("體感溫度", WeatherInfo.deg(c.feels), feelsSub, Modifier.weight(1f).offset(x = 0.dp))
            Tile("濕度", "${c.humidity}%", "露點 ${WeatherInfo.deg(w.dewPoint)}", Modifier.weight(1f))
        }
        Row {
            Tile("紫外線", "${w.uv.roundToInt()}", WeatherInfo.uvLevel(w.uv), Modifier.weight(1f))
            Tile("能見度", "${if (w.visibilityKm >= 10) w.visibilityKm.roundToInt() else String.format("%.1f", w.visibilityKm)} 公里", visSub, Modifier.weight(1f))
        }
        Row {
            Tile("氣壓", "${c.pressure.roundToInt()}", "百帕・$pSub", Modifier.weight(1f))
            Tile("雲量", "${c.cloud}%", if (c.precip > 0) "目前雨量 ${c.precip} 毫米" else "目前無降雨", Modifier.weight(1f))
        }
    }
}

@Composable
private fun AqiCard(aqi: Int, pm25: Double, pm10: Double) {
    val lv = WeatherInfo.aqiLevel(aqi)
    GlassCard(Modifier.fillMaxWidth(), title = "空氣品質 AQI") {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$aqi", color = Color(lv.color), fontSize = 40.sp, fontWeight = FontWeight.Light)
            Text("  ${lv.name}", color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        Text(lv.advice, color = Soft, fontSize = 13.sp)
        Canvas(Modifier.fillMaxWidth().height(22.dp).padding(top = 12.dp)) {
            val colors = listOf(0xFF4CD07D, 0xFFF2D14B, 0xFFFF9A3D, 0xFFF2545B, 0xFFA45BD6, 0xFF8C1C3A).map { Color(it) }
            drawRoundRect(Brush.horizontalGradient(colors), size = Size(size.width, 6.dp.toPx()), cornerRadius = CornerRadius(3.dp.toPx()))
            val x = (aqi.coerceIn(0, 300) / 300f) * size.width
            drawCircle(Color.White, 6.dp.toPx(), Offset(x, 3.dp.toPx()))
            drawCircle(Color(lv.color), 3.5.dp.toPx(), Offset(x, 3.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("PM2.5　${pm25.roundToInt()} μg/m³", color = Soft, fontSize = 13.sp)
            Text("PM10　${pm10.roundToInt()} μg/m³", color = Soft, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun SunMoonCard(w: Weather, city: City, d: Daily, accent: Color) {
    val start = Insights.dayStart(d.date, w.utcOffset)
    val now = System.currentTimeMillis() / 1000
    val f = ((now - d.sunrise).toFloat() / (d.sunset - d.sunrise).coerceAtLeast(1)).coerceIn(0f, 1f)
    val moonAt = if (now in start until start + 86400) now else start + 72000
    val phase = remember(moonAt / 3600) { Astro.phase(moonAt.toDouble()) }
    GlassCard(Modifier.fillMaxWidth(), title = "日出日落與月相") {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val r = minOf(size.width * 0.36f, size.height - 18.dp.toPx())
            val c = Offset(size.width / 2, size.height - 6.dp.toPx())
            val tl = Offset(c.x - r, c.y - r)
            val arcSize = Size(r * 2, r * 2)
            drawLine(Color.White.copy(alpha = 0.25f), Offset(c.x - r - 20.dp.toPx(), c.y), Offset(c.x + r + 20.dp.toPx(), c.y), 1.dp.toPx())
            drawArc(
                Color.White.copy(alpha = 0.35f), 180f, 180f, false, tl, arcSize,
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))),
            )
            drawArc(accent, 180f, 180f * f, false, tl, arcSize, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            val ang = PI * (1 - f)
            val p = Offset(c.x + (r * cos(ang)).toFloat(), c.y - (r * sin(ang)).toFloat())
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.6f), Color.Transparent), p, 22.dp.toPx()), 22.dp.toPx(), p)
            drawCircle(if (now in d.sunrise..d.sunset) Color(0xFFFFE08A) else Color.White.copy(alpha = 0.5f), 7.dp.toPx(), p)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("日出", color = Faint, fontSize = 12.sp)
                Text(WeatherInfo.hhmm(d.sunrise, w.utcOffset), color = Color.White, fontSize = 18.sp)
            }
            val len = (d.sunset - d.sunrise) / 60
            Text("日照 ${len / 60} 小時 ${len % 60} 分", color = Soft, fontSize = 12.sp, modifier = Modifier.align(Alignment.Bottom))
            Column(horizontalAlignment = Alignment.End) {
                Text("日落", color = Faint, fontSize = 12.sp)
                Text(WeatherInfo.hhmm(d.sunset, w.utcOffset), color = Color.White, fontSize = 18.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(46.dp)) {
                val r = size.minDimension / 2
                val c = center
                drawCircle(Color(0xFF2A3348), r, c)
                drawCircle(Color(0xFFF4EBD0), r, c)
                val off = if (phase <= 0.5) (-2 * r * (phase * 2)).toFloat() else (2 * r * (1 - (phase - 0.5) * 2)).toFloat()
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }) {
                    drawCircle(Color(0xFF232B3E), r * 1.02f, Offset(c.x + off, c.y))
                }
                drawCircle(Color.White.copy(alpha = 0.15f), r, c, style = Stroke(1.dp.toPx()))
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text(WeatherInfo.moonName(phase), color = Color.White, fontSize = 17.sp)
                Text("月面亮度 ${WeatherInfo.moonIllumination(phase)}%", color = Soft, fontSize = 12.sp)
            }
        }
        val rise = remember(start, city.id) { Astro.moonrise(start, city.lat, city.lon) }
        val set = remember(start, city.id) { Astro.moonset(start, city.lat, city.lon) }
        Text(
            "月出 ${rise?.let { WeatherInfo.hhmm(it, w.utcOffset) } ?: "當天無"}　月落 ${set?.let { WeatherInfo.hhmm(it, w.utcOffset) } ?: "當天無"}",
            color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp),
        )
        val next = remember(start) { Astro.nextPhases(start) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            next.forEach { (k, t) ->
                Column(Modifier.weight(1f)) {
                    Text(listOf("新月", "上弦月", "滿月", "下弦月")[k], color = Faint, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    Text(WeatherInfo.dateLabel(t, w.utcOffset), color = Color.White, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
internal fun WindCard(w: Weather) {
    val c = w.current
    val speed = c.windSpeed
    val duration = (6000 / (1 + speed / 6)).toInt().coerceIn(600, 8000)
    val inf = rememberInfiniteTransition(label = "wind")
    val rot by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(duration, easing = LinearEasing), RepeatMode.Restart), label = "blade")
    GlassCard(Modifier.fillMaxWidth(), title = "風") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(110.dp)) {
                val hub = Offset(size.width * 0.5f, size.height * 0.36f)
                drawLine(Color.White.copy(alpha = 0.7f), hub, Offset(hub.x, size.height), 3.dp.toPx(), cap = StrokeCap.Round)
                rotate(rot, hub) {
                    for (k in 0 until 3) {
                        rotate(k * 120f, hub) {
                            val blade = Path().apply {
                                moveTo(hub.x, hub.y)
                                quadraticBezierTo(hub.x + 9.dp.toPx(), hub.y - 18.dp.toPx(), hub.x + 2.dp.toPx(), hub.y - 36.dp.toPx())
                                quadraticBezierTo(hub.x - 4.dp.toPx(), hub.y - 18.dp.toPx(), hub.x, hub.y)
                                close()
                            }
                            drawPath(blade, Color.White)
                        }
                    }
                }
                drawCircle(Color.White, 4.dp.toPx(), hub)
            }
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text("${WeatherInfo.windDirName(c.windDir)}風 ${WeatherInfo.beaufort(speed)} 級", color = Color.White, fontSize = 20.sp)
                Text("風速 ${speed.roundToInt()} 公里/時", color = Soft, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                Text("陣風 ${c.windGust.roundToInt()} 公里/時", color = Soft, fontSize = 14.sp)
            }
            Canvas(Modifier.size(70.dp)) {
                val r = size.minDimension / 2 - 4.dp.toPx()
                drawCircle(Color.White.copy(alpha = 0.25f), r, center, style = Stroke(1.dp.toPx()))
                // arrow points where the wind blows to
                rotate(c.windDir.toFloat() + 180f, center) {
                    val p = Path().apply {
                        moveTo(center.x, center.y - r + 4.dp.toPx())
                        lineTo(center.x + 7.dp.toPx(), center.y + 6.dp.toPx())
                        lineTo(center.x, center.y + 2.dp.toPx())
                        lineTo(center.x - 7.dp.toPx(), center.y + 6.dp.toPx())
                        close()
                    }
                    drawPath(p, Color(0xFF8EC5FF))
                }
            }
        }
    }
}
