package tw.rcj811.yunweather

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.Scene
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.ui.CityManagerScreen
import tw.rcj811.yunweather.ui.BottomTabs
import tw.rcj811.yunweather.ui.ChartsTab
import tw.rcj811.yunweather.ui.CityPage
import tw.rcj811.yunweather.ui.DailyTab
import tw.rcj811.yunweather.ui.DayDetail
import tw.rcj811.yunweather.ui.HourlyTab
import tw.rcj811.yunweather.ui.WindTab
import tw.rcj811.yunweather.ui.MainViewModel
import tw.rcj811.yunweather.ui.SettingsScreen
import tw.rcj811.yunweather.ui.UpdateDialogs
import tw.rcj811.yunweather.ui.WidgetPreviewScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var startScreen by mutableStateOf("main")
    private var forcedScene by mutableStateOf<Scene?>(null)
    private var startTab by mutableStateOf(0)
    private var startDay by mutableStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        readIntent(intent)
        val settings = AppSettings(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8EC5FF), secondary = Color(0xFFFFC857))) {
                var screen by rememberSaveable { mutableStateOf(startScreen) }
                LaunchedEffect(startScreen) { screen = startScreen }
                var animate by remember { mutableStateOf(settings.animations) }

                val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    vm.refresh()
                }
                LaunchedEffect(Unit) {
                    if (!settings.askedPermissions) {
                        settings.askedPermissions = true
                        val perms = mutableListOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        permLauncher.launch(perms.toTypedArray())
                    } else {
                        vm.refresh()
                    }
                    vm.updater.check(auto = true)
                }
                // keep the weather fresh while the app is open: every time it comes back to the
                // foreground, and every 15 minutes while it stays open
                val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                        if (e == androidx.lifecycle.Lifecycle.Event.ON_START) vm.refreshIfStale()
                    }
                    lifecycleOwner.lifecycle.addObserver(obs)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
                }
                LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(15 * 60_000L)
                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) vm.refreshIfStale(14 * 60_000L)
                    }
                }

                BackHandler(enabled = screen != "main") { screen = "main" }
                when (screen) {
                    "cities" -> CityManagerScreen(vm) { screen = "main" }
                    "settings" -> SettingsScreen(
                        onBack = { screen = "main"; animate = settings.animations },
                        onWidgets = { screen = "widgets" },
                        onCheckUpdate = { vm.updater.check(auto = false) },
                        onRequestNotify = {
                            if (Build.VERSION.SDK_INT >= 33) permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        },
                    )
                    "widgets" -> WidgetPreviewScreen { screen = "settings" }
                    else -> MainScreen(vm, animate, forcedScene, startTab, startDay, onCities = { screen = "cities" }, onSettings = { screen = "settings" })
                }
                UpdateDialogs(vm.updater)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    /** 測試用參數：screen=settings/widgets/cities、scene=RAIN_DAY 等 */
    private fun readIntent(i: Intent?) {
        if (i?.getStringExtra("screen") == "widgethost") {
            // test-only: real widget host with many sizes
            startActivity(Intent(this, tw.rcj811.yunweather.widget.WidgetHostTestActivity::class.java)
                .putExtra("stress", i.getBooleanExtra("stress", false))
                .putExtra("wscale", i.getFloatExtra("wscale", 0f)))
            return
        }
        i?.getStringExtra("screen")?.let { startScreen = it }
        startTab = i?.getIntExtra("tab", 0) ?: 0
        startDay = i?.getIntExtra("day", -1) ?: -1
        forcedScene = i?.getStringExtra("scene")?.let { s -> Scene.entries.firstOrNull { it.name == s } }
    }
}

@Composable
private fun MainScreen(vm: MainViewModel, animate: Boolean, forced: Scene?, startTab: Int, startDay: Int, onCities: () -> Unit, onSettings: () -> Unit) {
    val cities = vm.cities
    val pager = rememberPagerState(pageCount = { cities.size })
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable(startTab) { mutableStateOf(startTab) }
    var scrolled by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage, tab) { scrolled = false }
    var day by rememberSaveable(startDay) { mutableStateOf(startDay) }
    BackHandler(enabled = day >= 0 || tab != 0) { if (day >= 0) day = -1 else tab = 0 }
    LaunchedEffect(vm.message) {
        vm.message?.let { snack.showSnackbar(it); vm.message = null }
    }
    fun sceneFor(i: Int): Pair<Scene, Int> {
        val w = cities.getOrNull(i)?.let { vm.weather[it.id] }
        if (forced != null) return forced to WeatherInfo.demoCode(forced)
        return if (w == null) Scene.PARTLY_DAY to 2 else WeatherInfo.scene(w) to w.current.code
    }
    val bg by animateColorAsState(Color(sceneFor(pager.currentPage).first.bg), tween(600), label = "bg")
    Box(Modifier.fillMaxSize().background(bg)) {
        if (tab == 0) HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
            val city = cities.getOrNull(page) ?: return@HorizontalPager
            val (scene, code) = sceneFor(page)
            CityPage(
                city = city, weather = vm.weather[city.id], scene = scene, code = code,
                animate = animate && page == pager.currentPage,
                refreshing = vm.refreshing, onRefresh = { vm.refresh() }, onDay = { day = it },
                onScrolled = { if (page == pager.currentPage) scrolled = it },
            )
        } else cities.getOrNull(pager.currentPage.coerceAtMost(cities.size - 1))?.let { c ->
            val s = sceneFor(pager.currentPage).first
            val w = vm.weather[c.id]
            when (tab) {
                1 -> HourlyTab(c, w, s)
                2 -> DailyTab(c, w, s) { day = it }
                3 -> WindTab(c, w, s)
                else -> ChartsTab(c, w, s)
            }
        }
        // once the page is scrolled, a solid strip keeps the text from running under the buttons
        val strip by androidx.compose.animation.core.animateFloatAsState(if (scrolled && tab == 0) 1f else 0f, label = "strip")
        Box(Modifier.fillMaxWidth().background(bg.copy(alpha = strip)).statusBarsPadding().height(48.dp))
        if (tab == 0) Box(
            Modifier.fillMaxWidth().height(110.dp)
                .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.85f), bg.copy(alpha = 0.5f), Color.Transparent)))
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCities) { Icon(Icons.Filled.Menu, "城市", tint = Color.White) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                if (cities.size > 1 && tab == 0) cities.indices.forEach { i ->
                    Box(
                        Modifier.padding(3.dp).size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape)
                            .background(Color.White.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f))
                    )
                }
            }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "設定", tint = Color.White) }
        }
        BottomTabs(tab, bg, Modifier.align(Alignment.BottomCenter)) { tab = it }
        if (day >= 0) cities.getOrNull(pager.currentPage)?.let { c -> DayDetail(c, vm.weather[c.id], day, sceneFor(pager.currentPage).first, { day = it }) { day = -1 } }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(24.dp).padding(bottom = 80.dp))
        Spacer(Modifier)
    }
}
