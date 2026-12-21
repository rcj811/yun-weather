package tw.rcj811.yunweather.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import tw.rcj811.yunweather.data.City
import tw.rcj811.yunweather.data.CityStore
import tw.rcj811.yunweather.data.Repository
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherCache
import tw.rcj811.yunweather.widget.WidgetUpdater

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val store = CityStore(app)
    private val cache = WeatherCache(app)

    var cities by mutableStateOf<List<City>>(emptyList())
        private set
    val weather = mutableStateMapOf<String, Weather>()
    var refreshing by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var useGps by mutableStateOf(store.useGps)
        private set
    val updater = UpdateController(app, viewModelScope)

    init {
        reload()
        // load the township table in the background so searching feels instant
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) { tw.rcj811.yunweather.data.TwTowns.all(app) }
    }

    fun reload() {
        cities = store.all()
        cities.forEach { c -> cache.get(c.id)?.let { weather[c.id] = it } }
        useGps = store.useGps
    }

    fun refresh(withGps: Boolean = true) {
        if (refreshing) return
        viewModelScope.launch {
            refreshing = true
            try {
                Repository.fixSavedPlaces(ctx)
                if (withGps) Repository.updateGps(ctx)
                reload()
                val before = System.currentTimeMillis()
                val m = Repository.refreshAll(ctx, cities)
                weather.putAll(m)
                val stale = cities.count { (m[it.id]?.fetchedAt ?: 0L) < before }
                if (stale > 0) message = if (m.isEmpty()) "無法連線，請檢查網路" else "部分城市更新失敗，顯示上次資料"
                WidgetUpdater.updateAll(ctx)
            } finally {
                refreshing = false
            }
        }
    }

    fun changeUseGps(v: Boolean) {
        store.useGps = v
        reload()
        refresh(withGps = v)
    }

    fun addCity(c: City) {
        store.add(c)
        reload()
        refresh(withGps = false)
    }

    fun removeCity(id: String) {
        store.remove(id)
        reload()
        WidgetUpdater.updateAll(ctx)
    }

    fun moveCity(from: Int, to: Int) {
        store.move(from, to)
        reload()
        WidgetUpdater.updateAll(ctx)
    }

    fun savedCities() = store.saved()
}
