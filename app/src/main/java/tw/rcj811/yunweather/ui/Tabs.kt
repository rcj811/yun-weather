package tw.rcj811.yunweather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.City
import tw.rcj811.yunweather.data.Insights
import tw.rcj811.yunweather.data.Scene
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherInfo
import kotlin.math.roundToInt

val NavHeight = 64.dp

/** 內容最下面要留的空間，才不會被分頁列蓋住 */
@Composable
fun bottomSpace() = NavHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp

@Composable
fun BottomTabs(tab: Int, bg: Color, modifier: Modifier, onTab: (Int) -> Unit) {
    val items = listOf("今天" to R.drawable.ic_n_today, "每小時" to R.drawable.ic_n_hour, "每日" to R.drawable.ic_n_day, "風" to R.drawable.ic_n_wind, "圖表" to R.drawable.ic_n_chart)
    Column(modifier.fillMaxWidth().background(bg.copy(alpha = 0.96f))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(NavHeight)) {
            items.forEachIndexed { i, (n, ic) ->
                val c = if (i == tab) Amber else TextSoft
                Column(Modifier.weight(1f).fillMaxSize().clickable { onTab(i) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(painterResource(ic), null, tint = c, modifier = Modifier.size(24.dp))
                    Text(n, color = c, fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** 其他分頁共用的外框：天氣背景 + 標題 */
@Composable
private fun ScenePage(scene: Scene, title: String, sub: String, topBar: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    val bg = Color(scene.bg)
    val back = when (scene) { Scene.RAIN_DAY -> R.drawable.glass_day; Scene.RAIN_NIGHT, Scene.TYPHOON -> R.drawable.glass_night; else -> scene.hero }
    // pointerInput: the detail page lies on top of the pager, touches must not fall through
    Box(Modifier.fillMaxSize().background(bg).pointerInput(Unit) {}) {
        Image(painterResource(back), null, Modifier.fillMaxWidth().height(340.dp), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxWidth().height(341.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.42f), bg.copy(alpha = 0.55f), bg))))
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            topBar()
            LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(bottom = bottomSpace())) {
                item {
                    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
                        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                        if (sub.isNotEmpty()) Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                    }
                }
                content()
            }
        }
    }
}

private fun LazyListScope.empty() = item { Text("正在取得天氣資料…", color = TextSoft, modifier = Modifier.padding(32.dp)) }

@Composable
internal fun WindArrow(dir: Int, size: Int = 18) = Canvas(Modifier.size(size.dp)) {
    rotate(dir + 180f) {
        val p = Path().apply {
            moveTo(center.x, 0f); lineTo(this@Canvas.size.width * 0.82f, this@Canvas.size.height); lineTo(center.x, this@Canvas.size.height * 0.76f); lineTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height); close()
        }
        drawPath(p, Rain)
    }
}

private val topGap = @Composable { androidx.compose.foundation.layout.Spacer(Modifier.height(48.dp)) }

@Composable
fun HourlyTab(city: City, w: Weather?, scene: Scene) = ScenePage(scene, "每小時預報", city.name, topGap) {
    val hs = w?.let { Insights.fromNow(it, 48) } ?: emptyList()
    if (w == null || hs.isEmpty()) { empty(); return@ScenePage }
    val groups = hs.groupBy { Insights.dayStart(it.time, w.utcOffset) }
    groups.forEach { (day, list) ->
        item(key = day) {
            val i = w.daily.indexOfFirst { Insights.dayStart(it.date, w.utcOffset) == day }
            GlassCard(Modifier.fillMaxWidth(), title = "${WeatherInfo.dayLabel(i, day, w.utcOffset)}　${WeatherInfo.dateLabel(day, w.utcOffset)}") {
                list.forEachIndexed { k, h ->
                    if (k > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (h === hs.first()) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), color = if (h === hs.first()) Amber else TextMain, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(52.dp))
                        Image(painterResource(WeatherInfo.icon(h.code, h.isDay)), null, Modifier.size(32.dp))
                        Text(WeatherInfo.deg(h.temp), color = TextMain, fontSize = 20.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.End, modifier = Modifier.width(52.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(WeatherInfo.text(h.code), color = TextMain, fontSize = 14.sp, maxLines = 1)
                            Text("體感 ${WeatherInfo.deg(h.feels)}　濕度 ${h.hum}%", color = TextFaint, fontSize = 12.sp, maxLines = 1)
                        }
                        Text("${h.pop}%", color = if (h.pop >= 20) Rain else TextFaint, fontSize = 15.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
fun DailyTab(city: City, w: Weather?, scene: Scene, onDay: (Int) -> Unit) = ScenePage(scene, "每日預報", "${city.name}・點一天看詳細", topGap) {
    if (w == null) { empty(); return@ScenePage }
    item { GlassCard(Modifier.fillMaxWidth()) { Text(Insights.weekOutlook(w.daily.take(7), w.utcOffset), color = TextMain, fontSize = 15.sp, lineHeight = 23.sp) } }
    itemsIndexed(w.daily) { i, d ->
        val hs = Insights.ofDay(w, d.date)
        GlassCard(Modifier.fillMaxWidth().clickable { onDay(i) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(58.dp)) {
                    Text(WeatherInfo.dayLabel(i, d.date, w.utcOffset), color = if (i == 0) Amber else TextMain, fontSize = 17.sp, maxLines = 1, softWrap = false)
                    Text(WeatherInfo.dateLabel(d.date, w.utcOffset), color = TextFaint, fontSize = 12.sp)
                }
                Image(painterResource(WeatherInfo.icon(d.code, true)), null, Modifier.size(40.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(WeatherInfo.text(d.code), color = TextMain, fontSize = 15.sp)
                    Text("降雨 ${d.pop}%", color = if (d.pop >= 30) Rain else TextFaint, fontSize = 13.sp)
                }
                Text("${WeatherInfo.deg(d.tMin)} / ${WeatherInfo.deg(d.tMax)}", color = TextMain, fontSize = 17.sp, maxLines = 1, softWrap = false)
                if (hs.isNotEmpty()) Icon(
                    painterResource(clothesIcons[Insights.clothesLevel(hs.minOf { it.feels }, hs.maxOf { it.feels })]), null,
                    tint = TextSoft, modifier = Modifier.padding(start = 10.dp).size(24.dp),
                )
            }
        }
    }
}

@Composable
fun WindTab(city: City, w: Weather?, scene: Scene) = ScenePage(scene, "風", city.name, topGap) {
    if (w == null) { empty(); return@ScenePage }
    val hs = Insights.fromNow(w, 24)
    item { WindCard(w) }
    item { WindChartCard(w, hs, "未來 24 小時") }
    if (hs.isNotEmpty()) item {
        GlassCard(Modifier.fillMaxWidth(), title = "逐時風向與風速") {
            hs.filterIndexed { i, _ -> i % 2 == 0 }.forEachIndexed { i, h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), color = if (i == 0) Amber else TextMain, fontSize = 15.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(56.dp))
                    WindArrow(h.wd)
                    Text("${WeatherInfo.windDirName(h.wd)}風 ${WeatherInfo.beaufort(h.ws)} 級", color = TextMain, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    Text("${h.ws.roundToInt()}（陣風 ${h.wg.roundToInt()}）", color = TextSoft, fontSize = 14.sp, maxLines = 1, softWrap = false)
                }
            }
            Text("箭頭指的是風吹去的方向，單位是公里/時。", color = TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
    item {
        val ds = w.daily.take(7)
        GlassCard(Modifier.fillMaxWidth(), title = "未來 7 天最大風速") {
            LineChart(ds.map { it.windMax }, ds.mapIndexed { i, d -> WeatherInfo.dayLabel(i, d.date, w.utcOffset) }, Rain, 100, minRange = 10.0, floorZero = true) { "${it.roundToInt()}" }
        }
    }
}

@Composable
fun ChartsTab(city: City, w: Weather?, scene: Scene) = ScenePage(scene, "圖表", city.name, topGap) {
    if (w == null) { empty(); return@ScenePage }
    val ds = w.daily.take(10)
    val names = ds.mapIndexed { i, d -> if (i == 0) "今天" else WeatherInfo.dateLabel(d.date, w.utcOffset) }
    val hs = Insights.fromNow(w, 48)
    item {
        GlassCard(Modifier.fillMaxWidth(), title = "10 天氣溫") {
            LineChart(ds.map { it.tMin }, names, Rain, 140, second = ds.map { it.tMax }, minRange = 6.0) { WeatherInfo.deg(it) }
            Text("黃線是每天最高溫，藍線是最低溫。", color = TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
    item {
        GlassCard(Modifier.fillMaxWidth(), title = "10 天降雨機率") {
            LineChart(ds.map { it.pop.toDouble() }, names, Color(0xFF6FA8FF), 110, minRange = 100.0, floorZero = true) { "${it.roundToInt()}%" }
        }
    }
    if (hs.size > 4) {
        val tick = hs.mapIndexed { i, h -> if (i % 8 == 0) (if (Insights.hour(h.time, w.utcOffset) < 8 && i > 0) WeatherInfo.dateLabel(h.time, w.utcOffset) + " " else "") + "${Insights.hour(h.time, w.utcOffset)}時" else "" }
        fun chart(title: String, c: Color, min: Double, zero: Boolean, fmt: (Double) -> String, v: (tw.rcj811.yunweather.data.Hourly) -> Double) =
            item { GlassCard(Modifier.fillMaxWidth(), title = title) { LineChart(hs.map(v), tick, c, 110, minRange = min, floorZero = zero, fmt = fmt) } }
        chart("48 小時氣溫", Amber, 6.0, false, { WeatherInfo.deg(it) }) { it.temp }
        chart("48 小時雨量（毫米/時）", Rain, 2.0, true, { String.format("%.1f", it) }) { it.precip }
        chart("48 小時濕度", Color(0xFF7FD6C9), 20.0, false, { "${it.roundToInt()}%" }) { it.hum.toDouble() }
        chart("48 小時雲量", Color(0xFFB9C4D3), 100.0, true, { "${it.roundToInt()}%" }) { it.cloud.toDouble() }
        chart("48 小時氣壓（百帕）", Color(0xFF8FD8C8), 6.0, false, { "${it.roundToInt()}" }) { it.p }
    }
}

// ------------------------------------------------------------------ 某一天的詳細天氣

@Composable
fun DayDetail(city: City, w: Weather?, index: Int, scene: Scene, onIndex: (Int) -> Unit, onBack: () -> Unit) {
    val d = w?.daily?.getOrNull(index)
    ScenePage(scene, if (index == 0) "今天的天氣" else if (index == 1) "明天的天氣" else "這一天的天氣", city.name, topBar = {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 6.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
    }) {
        if (w == null || d == null) { empty(); return@ScenePage }
        val hs = Insights.ofDay(w, d.date)
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton({ onIndex(index - 1) }, enabled = index > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "前一天", tint = if (index > 0) Color.White else Color.White.copy(alpha = 0.2f)) }
                    Text("${WeatherInfo.dateLabel(d.date, w.utcOffset)}　${WeatherInfo.dayLabel(if (index < 2) index + 100 else index, d.date, w.utcOffset)}", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    val more = index < w.daily.size - 1
                    IconButton({ onIndex(index + 1) }, enabled = more) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "後一天", tint = if (more) Color.White else Color.White.copy(alpha = 0.2f)) }
                }
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(WeatherInfo.icon(d.code, true)), null, Modifier.size(56.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("${WeatherInfo.deg(d.tMin)} / ${WeatherInfo.deg(d.tMax)}", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Light)
                        Text("${WeatherInfo.text(d.code)}　降雨 ${d.pop}%", color = TextSoft, fontSize = 15.sp)
                    }
                }
                Text(Insights.dayOutlook(d, hs), color = TextMain, fontSize = 15.sp, lineHeight = 23.sp)
            }
        }
        if (hs.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth(), title = "分時段") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        Insights.parts(hs, w.utcOffset).forEach { p ->
                            Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(p.name, color = TextMain, fontSize = 15.sp)
                                Image(painterResource(WeatherInfo.icon(Insights.mainCode(p.hours), p.name == "早上" || p.name == "下午")), null, Modifier.padding(vertical = 4.dp).size(38.dp))
                                Text("${WeatherInfo.deg(p.hours.minOf { it.temp })} / ${WeatherInfo.deg(p.hours.maxOf { it.temp })}", color = TextMain, fontSize = 14.sp, maxLines = 1, softWrap = false)
                                Metric(R.drawable.ic_m_umbrella, "${p.hours.maxOf { it.pop }}%")
                                Metric(R.drawable.ic_m_drop, "${p.hours.map { it.hum }.average().roundToInt()}%")
                                Metric(R.drawable.ic_n_wind, "${p.hours.maxOf { it.ws }.roundToInt()}")
                            }
                        }
                    }
                    Text("圖示依序是降雨機率、濕度、風速（公里/時）。", color = TextFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
            item {
                var pick by remember { mutableIntStateOf(0) }
                val names = listOf("氣溫", "降雨", "雲量", "風速", "濕度", "紫外線")
                GlassCard(Modifier.fillMaxWidth(), title = "一天的變化") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        names.forEachIndexed { i, n ->
                            Text(
                                n, color = if (i == pick) Color(0xFF1B1B1B) else TextMain, fontSize = 14.sp, maxLines = 1, softWrap = false,
                                modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(if (i == pick) Amber else Color.White.copy(alpha = 0.08f)).clickable { pick = i }.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                    val x = hourTicks(hs, w.utcOffset, 4)
                    when (pick) {
                        0 -> LineChart(hs.map { it.temp }, x, Amber, minRange = 5.0) { WeatherInfo.deg(it) }
                        1 -> LineChart(hs.map { it.pop.toDouble() }, x, Rain, minRange = 100.0, floorZero = true) { "${it.roundToInt()}%" }
                        2 -> LineChart(hs.map { it.cloud.toDouble() }, x, Color(0xFFB9C4D3), minRange = 100.0, floorZero = true) { "${it.roundToInt()}%" }
                        3 -> LineChart(hs.map { it.ws }, x, Rain, minRange = 10.0, floorZero = true) { "${it.roundToInt()}" }
                        4 -> LineChart(hs.map { it.hum.toDouble() }, x, Color(0xFF7FD6C9), minRange = 20.0) { "${it.roundToInt()}%" }
                        else -> LineChart(hs.map { it.uv }, x, Color(0xFFB79CFF), minRange = 3.0, floorZero = true) { "${it.roundToInt()}" }
                    }
                }
            }
            item { ClothesCard(hs.minOf { it.feels }, hs.maxOf { it.feels }) }
            item {
                val day = hs.filter { Insights.hour(it.time, w.utcOffset) in 7..18 }
                val night = hs.filter { Insights.hour(it.time, w.utcOffset) >= 19 }
                ActivityCard(Insights.activities(day, night, (w.daily.getOrNull(index + 1)?.pop ?: 0) >= 60), "適合做什麼")
            }
        }
        item { SunMoonCard(w, city, d, Color(scene.accent)) }
        item { PhotoCard(w, city, d) }
    }
}

@Composable
private fun Metric(icon: Int, text: String) = Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(painterResource(icon), null, tint = Rain, modifier = Modifier.size(15.dp))
    Text(" $text", color = TextSoft, fontSize = 13.sp, maxLines = 1, softWrap = false)
}
