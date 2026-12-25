package tw.rcj811.yunweather.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.coroutines.resume

object TaiwanCities {
    val all = listOf(
        City("tw_taipei", "臺北市", 25.0375, 121.5637),
        City("tw_newtaipei", "新北市", 25.0120, 121.4650),
        City("tw_keelung", "基隆市", 25.1283, 121.7419),
        City("tw_taoyuan", "桃園市", 24.9937, 121.3010),
        City("tw_hsinchucity", "新竹市", 24.8039, 120.9647),
        City("tw_hsinchu", "新竹縣", 24.8270, 121.0130),
        City("tw_miaoli", "苗栗縣", 24.5602, 120.8214),
        City("tw_taichung", "臺中市", 24.1477, 120.6736),
        City("tw_changhua", "彰化縣", 24.0518, 120.5161),
        City("tw_nantou", "南投縣", 23.9096, 120.6847),
        City("tw_yunlin", "雲林縣", 23.7092, 120.4313),
        City("tw_chiayicity", "嘉義市", 23.4801, 120.4491),
        City("tw_chiayi", "嘉義縣", 23.4518, 120.2555),
        City("tw_tainan", "臺南市", 22.9997, 120.2270),
        City("tw_kaohsiung", "高雄市", 22.6273, 120.3014),
        City("tw_pingtung", "屏東縣", 22.6690, 120.4862),
        City("tw_yilan", "宜蘭縣", 24.7021, 121.7378),
        City("tw_hualien", "花蓮縣", 23.9871, 121.6015),
        City("tw_taitung", "臺東縣", 22.7583, 121.1444),
        City("tw_penghu", "澎湖縣", 23.5711, 119.5793),
        City("tw_kinmen", "金門縣", 24.4321, 118.3171),
        City("tw_lienchiang", "連江縣", 26.1605, 119.9517),
    )
    val default = all.first()
}

class CityStore(ctx: Context) {
    private val p = ctx.getSharedPreferences("cities", Context.MODE_PRIVATE)

    var useGps: Boolean
        get() = p.getBoolean("useGps", true)
        set(v) = p.edit().putBoolean("useGps", v).apply()

    fun saved(): List<City> {
        val s = p.getString("list", null) ?: return emptyList()
        return try {
            val a = JSONArray(s); (0 until a.length()).map { City.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) { emptyList() }
    }

    fun setSaved(list: List<City>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        p.edit().putString("list", a.toString()).apply()
    }

    fun add(c: City) { if (saved().none { it.id == c.id }) setSaved(saved() + c) }
    fun remove(id: String) = setSaved(saved().filter { it.id != id })
    fun move(from: Int, to: Int) {
        val l = saved().toMutableList()
        if (from !in l.indices || to !in l.indices) return
        val c = l.removeAt(from); l.add(to, c); setSaved(l)
    }

    fun gpsCity(): City? {
        if (!p.contains("gpsLat")) return null
        return City("gps", p.getString("gpsName", "目前位置") ?: "目前位置",
            p.getFloat("gpsLat", 0f).toDouble(), p.getFloat("gpsLon", 0f).toDouble(), isGps = true)
    }

    fun setGps(lat: Double, lon: Double, name: String?) {
        p.edit().putFloat("gpsLat", lat.toFloat()).putFloat("gpsLon", lon.toFloat())
            .putString("gpsName", name ?: gpsCity()?.name ?: "目前位置").apply()
    }

    /** 首頁要顯示的城市清單：目前位置（若開啟）+ 自選城市；全空時給臺北市 */
    fun all(): List<City> {
        val l = mutableListOf<City>()
        if (useGps) gpsCity()?.let { l.add(it) }
        l.addAll(saved())
        if (l.isEmpty()) l.add(TaiwanCities.default)
        return l
    }
}

class WeatherCache(ctx: Context) {
    private val p = ctx.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
    fun get(id: String): Weather? = p.getString(id, null)?.let {
        try { Weather.fromJson(JSONObject(it)) } catch (e: Exception) { null }
    }
    fun put(id: String, w: Weather) = p.edit().putString(id, w.toJson().toString()).apply()
}

class AppSettings(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun b(k: String, def: Boolean) = p.getBoolean(k, def)
    private fun set(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()

    var notify: Boolean get() = b("notify", true); set(v) = set("notify", v)
    var notifyRain: Boolean get() = b("notifyRain", true); set(v) = set("notifyRain", v)
    var notifyAir: Boolean get() = b("notifyAir", true); set(v) = set("notifyAir", v)
    var notifyMorning: Boolean get() = b("notifyMorning", true); set(v) = set("notifyMorning", v)
    var animations: Boolean get() = b("anim", true); set(v) = set("anim", v)
    var askedPermissions: Boolean get() = b("asked", false); set(v) = set("asked", v)
    /** 透明時鐘字後面的半透明底板，0（全透明）～100（不透明）。黑字版預設 65，白字版預設 0 */
    fun clearPanel(blackText: Boolean): Int {
        val k = if (blackText) "black" else "white"
        val old = p.getInt("panel_$k", -1)          // v1.0.41 stored four steps
        val def = if (old in 0..3) intArrayOf(0, 45, 65, 86)[old] else if (blackText) 65 else 0
        return p.getInt("plate_$k", def).coerceIn(0, 100)
    }
    fun setClearPanel(blackText: Boolean, v: Int) = p.edit().putInt(if (blackText) "plate_black" else "plate_white", v).apply()

    /** 小工具字體倍率：0.8～1.5，1.0 為標準 */
    var widgetScale: Float
        get() = p.getFloat("wscale", 1.0f)
        set(v) = p.edit().putFloat("wscale", v).apply()

    fun getLong(k: String) = p.getLong(k, 0L)
    fun putLong(k: String, v: Long) = p.edit().putLong(k, v).apply()
    fun getString(k: String) = p.getString(k, "") ?: ""
    fun putString(k: String, v: String) = p.edit().putString(k, v).apply()
}

object LocationHelper {
    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun current(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { try { lm.isProviderEnabled(it) } catch (e: Exception) { false } }
        for (pr in providers.take(2)) {
            val loc = withTimeoutOrNull(10000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        LocationManagerCompat.getCurrentLocation(lm, pr, signal, ContextCompat.getMainExecutor(ctx)) { l ->
                            if (cont.isActive) cont.resume(l)
                        }
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (loc != null) return loc
        }
        return providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }
            .maxByOrNull { it.time }
    }

    @Suppress("DEPRECATION")
    suspend fun placeName(ctx: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val a = Geocoder(ctx, Locale.TAIWAN).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return@withContext null
            val district = listOf(a.subLocality, a.locality, a.subAdminArea).firstOrNull { s -> !s.isNullOrBlank() && (s.endsWith("區") || s.endsWith("鄉") || s.endsWith("鎮") || s.endsWith("市")) }
            val county = a.adminArea
            when {
                district != null && county != null && district != county -> "$county $district"
                district != null -> district
                else -> county ?: a.locality
            }
        } catch (e: Exception) { null }
    }
}
