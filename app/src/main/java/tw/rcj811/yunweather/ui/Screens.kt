package tw.rcj811.yunweather.ui

import androidx.compose.ui.layout.ContentScale
import kotlin.math.roundToInt
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import tw.rcj811.yunweather.BuildConfig
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.City
import tw.rcj811.yunweather.data.TaiwanCities
import tw.rcj811.yunweather.data.TwTowns
import tw.rcj811.yunweather.data.WeatherApi
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.widget.WidgetUpdater
import tw.rcj811.yunweather.work.RefreshWorker

private val ScreenBg = Color(0xFF0B1220)
private val Soft = Color.White.copy(alpha = 0.65f)

@Composable
private fun ScreenScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(ScreenBg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = Color.White) }
            Text(title, color = Color.White, fontSize = 20.sp)
        }
        content()
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Color.White else Color.White.copy(alpha = 0.4f), fontSize = 16.sp)
            if (sub != null) Text(sub, color = Soft, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Color(0xFF8EC5FF), fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp))
}

@Composable
fun CityManagerScreen(vm: MainViewModel, onBack: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(vm.savedCities()) }
    if (adding) {
        AddCityScreen(onBack = { adding = false }) { c ->
            vm.addCity(c); saved = vm.savedCities(); adding = false
        }
        return
    }
    ScreenScaffold("城市管理", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SwitchRow("使用目前位置", "以 GPS 自動顯示所在地天氣", vm.useGps) { vm.changeUseGps(it) }
            Section("我的城市")
            if (saved.isEmpty()) Text("還沒有加入城市", color = Soft, modifier = Modifier.padding(20.dp))
            saved.forEachIndexed { i, c ->
                val w = vm.weather[c.id]
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (w != null) Image(painterResource(WeatherInfo.iconNow(w)), null, Modifier.size(34.dp))
                    else Spacer(Modifier.size(34.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(c.name, color = Color.White, fontSize = 16.sp)
                        if (w != null) Text("${WeatherInfo.text(w.current.code)}　${WeatherInfo.deg(w.current.temp)}", color = Soft, fontSize = 13.sp)
                    }
                    IconButton(onClick = { vm.moveCity(i, i - 1); saved = vm.savedCities() }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, "上移", tint = if (i > 0) Color.White else Color.Gray)
                    }
                    IconButton(onClick = { vm.moveCity(i, i + 1); saved = vm.savedCities() }, enabled = i < saved.size - 1) {
                        Icon(Icons.Filled.KeyboardArrowDown, "下移", tint = if (i < saved.size - 1) Color.White else Color.Gray)
                    }
                    IconButton(onClick = { vm.removeCity(c.id); saved = vm.savedCities() }) {
                        Icon(Icons.Filled.Delete, "刪除", tint = Color(0xFFFF8A80))
                    }
                }
            }
            TextButton(onClick = { adding = true }, modifier = Modifier.padding(16.dp)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("新增城市", fontSize = 16.sp)
            }
            Text("第一個城市會顯示在桌面小工具上。", color = Soft, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCityScreen(onBack: () -> Unit, onPick: (City) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        results = emptyList()
        if (q.trim().length < 2) return@LaunchedEffect
        delay(450)
        searching = true
        results = try { WeatherApi.searchPlaces(q.trim()) } catch (e: Exception) { emptyList() }
        searching = false
    }
    ScreenScaffold("新增城市", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            OutlinedTextField(
                value = q, onValueChange = { q = it },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                placeholder = { Text("搜尋鄉鎮市區，例如：鼓山、板橋、礁溪") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Close, "清除") } },
                singleLine = true,
            )
            val towns = remember(q) { if (q.isBlank()) emptyList() else TwTowns.search(ctx, q).take(30) }
            if (towns.isNotEmpty()) {
                Section("鄉鎮市區")
                towns.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(t.toCity()) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.LocationOn, null, tint = Color(0xFFFFC857))
                        Text(t.name, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            val local = TaiwanCities.all.filter { q.isBlank() || it.name.contains(q.trim()) || it.name.replace("臺", "台").contains(q.trim()) }
            if (local.isNotEmpty()) {
                Section("縣市")
                FlowRow(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    local.forEach { c ->
                        Text(
                            c.name, color = Color.White, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f))
                                .clickable { onPick(c) }.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            if (searching) Text("搜尋中…", color = Soft, modifier = Modifier.padding(20.dp))
            if (results.isNotEmpty()) {
                Section("其他地點（村里、景點，可能有同名的地方，請看清楚縣市）")
                results.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.LocationOn, null, tint = Color(0xFF8EC5FF))
                        Text(c.name, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onWidgets: () -> Unit, onCheckUpdate: () -> Unit, onRequestNotify: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember { AppSettings(ctx) }
    var notify by remember { mutableStateOf(s.notify) }
    var rain by remember { mutableStateOf(s.notifyRain) }
    var air by remember { mutableStateOf(s.notifyAir) }
    var morning by remember { mutableStateOf(s.notifyMorning) }
    var anim by remember { mutableStateOf(s.animations) }
    ScreenScaffold("設定", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section("通知")
            SwitchRow("天氣通知", "關掉後不會收到任何通知", notify) {
                notify = it; s.notify = it
                if (it) onRequestNotify()
            }
            SwitchRow("降雨提醒", "接下來幾小時可能下雨時提醒帶傘", rain, notify) { rain = it; s.notifyRain = it }
            SwitchRow("空氣品質提醒", "AQI 超過 100 時提醒", air, notify) { air = it; s.notifyAir = it }
            SwitchRow("早安天氣", "每天早上 6～9 點送上今日天氣", morning, notify) { morning = it; s.notifyMorning = it }
            Section("顯示")
            SwitchRow("動態圖卡", "下雨、下雪、陽光等動畫（關閉可省電）", anim) { anim = it; s.animations = it }
            Section("桌面小工具")
            var wscale by remember { mutableStateOf(s.widgetScale.coerceIn(0.8f, 1.5f)) }
            SliderRow("小工具字體大小", "字也會跟著小工具拉大而自動變大", wscale * 100, 80f..150f, "小", "大", {
                s.widgetScale = wscale; WidgetUpdater.updateAll(ctx)
            }) { wscale = it / 100f }
            listOf(true, false).forEach { black ->
                var panel by remember { mutableStateOf(s.clearPanel(black).toFloat()) }
                SliderRow(
                    if (black) "透明時鐘（黑字）的底板" else "透明時鐘（白字）的底板", "左右拖拉，下面會即時預覽", panel, 0f..100f, "透明", "最濃",
                    { s.setClearPanel(black, panel.roundToInt()); WidgetUpdater.updateAll(ctx) },
                ) { panel = it }
                PlatePreview(black, panel / 100f)
            }
            Row(Modifier.fillMaxWidth().clickable(onClick = onWidgets).padding(horizontal = 20.dp, vertical = 14.dp)) {
                Column {
                    Text("預覽小工具", color = Color.White, fontSize = 16.sp)
                    Text("長按桌面空白處 →「小工具」→ 找「云天氣」即可加入", color = Soft, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth().clickable {
                WidgetUpdater.updateAll(ctx); RefreshWorker.runNow(ctx)
            }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Column {
                    Text("立即更新小工具", color = Color.White, fontSize = 16.sp)
                    Text("小工具平常約每小時自動更新一次", color = Soft, fontSize = 12.sp)
                }
            }
            Section("關於")
            Row(Modifier.fillMaxWidth().clickable(onClick = onCheckUpdate).padding(horizontal = 20.dp, vertical = 14.dp)) {
                Column {
                    Text("檢查更新", color = Color.White, fontSize = 16.sp)
                    Text("目前版本 v${BuildConfig.VERSION_NAME}；開啟 App 時也會自動檢查", color = Soft, fontSize = 12.sp)
                }
            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("云天氣 v${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 16.sp)
                Text("天氣與空氣品質資料：Open-Meteo；鄉鎮市區界線：內政部開放資料", color = Soft, fontSize = 12.sp)
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
fun WidgetPreviewScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    ScreenScaffold("小工具預覽", onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(Color(0xFF1F2A3A)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val items = listOf(
                Triple("小方塊 2×2", 170, 170),
                Triple("時鐘 4×2", 340, 170),
                Triple("逐時 4×1", 340, 90),
                Triple("大張 4×4", 340, 340),
                Triple("透明時鐘 4×2・白字（深色桌布用）", 340, 190),
                Triple("透明時鐘 4×2・黑字（淺色桌布用）", 340, 190),
            )
            items.forEachIndexed { i, (name, wdp, hdp) ->
                Text(name, color = Soft, fontSize = 13.sp)
                Box(Modifier.size(wdp.dp, hdp.dp).background(if (i == 5) Color(0xFFE9EDF2) else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))) {
                    AndroidView(
                        factory = { c -> FrameLayout(c) },
                        modifier = Modifier.fillMaxSize(),
                        update = { frame ->
                            frame.removeAllViews()
                            val rv = WidgetUpdater.buildFor(ctx, i, wdp.toFloat(), hdp.toFloat())
                            frame.addView(rv.apply(ctx, frame))
                        },
                    )
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

/** 拖拉條：拖的時候只改畫面，放開才存檔並更新桌面小工具 */
@Composable
private fun SliderRow(
    title: String, sub: String, value: Float, range: ClosedFloatingPointRange<Float>, low: String, high: String,
    onDone: () -> Unit, onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text("${value.roundToInt()}%", color = Color(0xFF8EC5FF), fontSize = 18.sp, maxLines = 1, softWrap = false)
        }
        Text(sub, color = Soft, fontSize = 12.sp)
        androidx.compose.material3.Slider(
            value = value, onValueChange = { onChange(it.roundToInt().toFloat()) }, onValueChangeFinished = onDone, valueRange = range,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Color(0xFF8EC5FF), activeTrackColor = Color(0xFF8EC5FF), inactiveTrackColor = Color.White.copy(alpha = 0.15f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(low, color = Soft, fontSize = 12.sp)
            Text(high, color = Soft, fontSize = 12.sp)
        }
    }
}

/** 底板深淺的即時預覽，背景故意用明暗交錯的圖 */
@Composable
private fun PlatePreview(black: Boolean, alpha: Float) {
    val ink = if (black) Color(0xFF111111) else Color.White
    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(104.dp).clip(RoundedCornerShape(16.dp))) {
        Image(painterResource(tw.rcj811.yunweather.R.drawable.scene_snow), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Row(
            Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(18.dp))
                .background((if (black) Color.White else Color(0xFF0B1018)).copy(alpha = alpha)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("12:03", color = ink, fontSize = 38.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
            Image(painterResource(tw.rcj811.yunweather.R.drawable.ic_w_sun_cloud), null, Modifier.size(44.dp))
            Text(" 25°", color = ink, fontSize = 26.sp, maxLines = 1, softWrap = false)
        }
    }
}
