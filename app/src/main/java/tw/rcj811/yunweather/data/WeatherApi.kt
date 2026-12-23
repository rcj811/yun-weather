package tw.rcj811.yunweather.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** 天氣資料來源：Open-Meteo（免金鑰，涵蓋全台灣） */
object WeatherApi {

    /** 行動網路偶爾會斷一下：失敗時再試一次 */
    private fun get(url: String): String = try { getOnce(url) } catch (e: java.io.IOException) { Thread.sleep(800); getOnce(url) }

    private fun getOnce(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 12000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "YunWeather-Android")
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw RuntimeException("HTTP $code $body")
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun f(v: Double) = String.format(Locale.US, "%.4f", v)

    private fun JSONArray.d(i: Int, def: Double = 0.0) = if (isNull(i)) def else optDouble(i, def)
    private fun JSONArray.n(i: Int, def: Int = 0) = if (isNull(i)) def else optDouble(i, def.toDouble()).toInt()
    private fun JSONArray.l(i: Int) = if (isNull(i)) 0L else optLong(i, 0L)

    suspend fun fetch(lat: Double, lon: Double): Weather = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${f(lat)}&longitude=${f(lon)}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code," +
            "cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
            "&hourly=temperature_2m,precipitation_probability,weather_code,is_day,uv_index,visibility,dew_point_2m," +
            "apparent_temperature,relative_humidity_2m,precipitation,cloud_cover,wind_speed_10m,wind_direction_10m,wind_gusts_10m,pressure_msl" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset," +
            "uv_index_max,wind_speed_10m_max" +
            "&timezone=auto&timeformat=unixtime&forecast_days=10"
        val o = JSONObject(get(url))
        val offset = o.optInt("utc_offset_seconds", 8 * 3600)
        val c = o.getJSONObject("current")
        val current = Current(
            time = c.getLong("time"),
            temp = c.optDouble("temperature_2m", 0.0),
            feels = c.optDouble("apparent_temperature", 0.0),
            humidity = c.optDouble("relative_humidity_2m", 0.0).toInt(),
            code = c.optInt("weather_code", 0),
            isDay = c.optInt("is_day", 1) == 1,
            windSpeed = c.optDouble("wind_speed_10m", 0.0),
            windDir = c.optDouble("wind_direction_10m", 0.0).toInt(),
            windGust = c.optDouble("wind_gusts_10m", 0.0),
            pressure = c.optDouble("pressure_msl", 1013.0),
            cloud = c.optDouble("cloud_cover", 0.0).toInt(),
            precip = c.optDouble("precipitation", 0.0),
        )
        val h = o.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        val now = System.currentTimeMillis() / 1000
        var i0 = 0
        for (i in 0 until ht.length()) {
            if (ht.getLong(i) <= now) i0 = i else break
        }
        val temps = h.getJSONArray("temperature_2m")
        val pops = h.getJSONArray("precipitation_probability")
        val codes = h.getJSONArray("weather_code")
        val days = h.getJSONArray("is_day")
        val uvs = h.getJSONArray("uv_index")
        val vis = h.getJSONArray("visibility")
        val dews = h.getJSONArray("dew_point_2m")
        val fe = h.getJSONArray("apparent_temperature"); val hu = h.getJSONArray("relative_humidity_2m"); val pr = h.getJSONArray("precipitation")
        val cc = h.getJSONArray("cloud_cover"); val hw = h.getJSONArray("wind_speed_10m"); val hd = h.getJSONArray("wind_direction_10m")
        val hg = h.getJSONArray("wind_gusts_10m"); val hp = h.getJSONArray("pressure_msl")
        val all = (0 until ht.length()).filter { !temps.isNull(it) }.map {
            Hourly(
                ht.getLong(it), temps.d(it), pops.n(it), codes.n(it), days.n(it, 1) == 1, fe.d(it), hu.n(it), pr.d(it), cc.n(it),
                hw.d(it), hd.n(it), hg.d(it), uvs.d(it), vis.d(it, 10000.0), hp.d(it, 1013.0), dews.d(it),
            )
        }
        val hourly = (i0 until minOf(i0 + 25, ht.length())).map {
            Hourly(ht.getLong(it), temps.d(it), pops.n(it), codes.n(it), days.n(it, 1) == 1)
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val dc = d.getJSONArray("weather_code")
        val dmax = d.getJSONArray("temperature_2m_max")
        val dmin = d.getJSONArray("temperature_2m_min")
        val dpop = d.getJSONArray("precipitation_probability_max")
        val sr = d.getJSONArray("sunrise")
        val ss = d.getJSONArray("sunset")
        val duv = d.getJSONArray("uv_index_max")
        val dw = d.getJSONArray("wind_speed_10m_max")
        val daily = (0 until minOf(10, dt.length())).map {
            // the daily code is the worst hour of the day; a few drops at 8 % should not turn the whole day into "drizzle"
            val hs = all.filter { h -> h.time >= dt.getLong(it) && h.time < dt.getLong(it) + 86400 }
            val code = if (dc.n(it) in 51..57 && dpop.n(it) < 20 && hs.size > 12) Insights.mainCode(hs.map { h -> if (h.code >= 51) h.copy(code = 3) else h }) else dc.n(it)
            Daily(dt.getLong(it), code, dmax.d(it), dmin.d(it), dpop.n(it), sr.l(it), ss.l(it), duv.d(it), dw.d(it))
        }
        val air = try { fetchAir(lat, lon) } catch (e: Exception) { null }
        val marine = try { fetchMarine(lat, lon) } catch (e: Exception) { null }
        Weather(
            fetchedAt = System.currentTimeMillis(),
            utcOffset = offset,
            current = current,
            hourly = hourly,
            daily = daily,
            uv = uvs.d(i0),
            visibilityKm = vis.d(i0, 10000.0) / 1000.0,
            dewPoint = dews.d(i0),
            air = air,
            all = all,
            marine = marine,
        )
    }

    /** 沿海代表點：內陸也看得到最近海域的浪與潮汐 */
    private val coasts = listOf(
        Triple("基隆外海", 25.20, 121.75), Triple("淡水外海", 25.22, 121.35), Triple("桃園外海", 25.10, 121.05), Triple("新竹外海", 24.85, 120.85),
        Triple("苗栗外海", 24.60, 120.62), Triple("臺中外海", 24.30, 120.40), Triple("彰化外海", 23.98, 120.22), Triple("雲林外海", 23.72, 120.08),
        Triple("嘉義外海", 23.38, 120.02), Triple("臺南外海", 22.98, 120.05), Triple("高雄外海", 22.60, 120.20), Triple("屏東外海", 22.38, 120.38),
        Triple("墾丁外海", 21.88, 120.80), Triple("臺東外海", 22.73, 121.22), Triple("花蓮外海", 23.97, 121.68), Triple("宜蘭外海", 24.82, 121.90),
        Triple("澎湖外海", 23.50, 119.55), Triple("金門外海", 24.38, 118.30), Triple("馬祖外海", 26.15, 119.98), Triple("蘭嶼外海", 22.02, 121.50), Triple("綠島外海", 22.66, 121.45),
    )

    private fun fetchMarine(lat: Double, lon: Double): Marine? {
        fun dist(c: Triple<String, Double, Double>): Double { val a = c.second - lat; val b = (c.third - lon) * 0.915; return a * a + b * b }
        val c = coasts.minByOrNull { dist(it) }!!
        if (dist(c) > 1.2) return null
        val url = "https://marine-api.open-meteo.com/v1/marine?latitude=${f(c.second)}&longitude=${f(c.third)}" +
            "&current=wave_height,wave_period,sea_surface_temperature&hourly=wave_height,sea_level_height_msl" +
            "&timezone=auto&timeformat=unixtime&forecast_days=3&cell_selection=sea"
        val o = JSONObject(get(url))
        val cur = o.getJSONObject("current")
        if (cur.isNull("wave_height")) return null
        val h = o.getJSONObject("hourly"); val t = h.getJSONArray("time"); val wh = h.getJSONArray("wave_height"); val sl = h.getJSONArray("sea_level_height_msl")
        val now = System.currentTimeMillis() / 1000
        val next = (0 until t.length()).filter { t.getLong(it) in (now - 3600)..(now + 86400) }
        return Marine(
            c.first, cur.getDouble("wave_height"), cur.optDouble("wave_period", 0.0), cur.optDouble("sea_surface_temperature", 0.0).let { if (it.isNaN()) 0.0 else it },
            next.maxOfOrNull { wh.d(it) } ?: 0.0, (0 until t.length()).filter { !sl.isNull(it) }.map { t.getLong(it) to sl.getDouble(it) },
        )
    }

    private fun fetchAir(lat: Double, lon: Double): Air {
        val url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${f(lat)}&longitude=${f(lon)}" +
            "&current=us_aqi,pm2_5,pm10&timezone=auto"
        val c = JSONObject(get(url)).getJSONObject("current")
        return Air(c.optDouble("us_aqi", 0.0).toInt(), c.optDouble("pm2_5", 0.0), c.optDouble("pm10", 0.0))
    }

    /** 以名稱搜尋台灣地點（鄉鎮、景點） */
    suspend fun searchPlaces(q: String): List<City> = withContext(Dispatchers.IO) {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(q, "UTF-8")}" +
            "&count=20&language=zh&format=json&countryCode=TW"
        val arr = JSONObject(get(url)).optJSONArray("results") ?: return@withContext emptyList()
        (0 until arr.length()).map {
            val r = arr.getJSONObject(it)
            val admin = r.optString("admin1", "")
            val name = r.optString("name", "")
            City(
                id = "geo_" + r.optLong("id"),
                name = if (admin.isNotEmpty() && admin != name) "$name（$admin）" else name,
                lat = r.getDouble("latitude"),
                lon = r.getDouble("longitude"),
            )
        }
    }
}
