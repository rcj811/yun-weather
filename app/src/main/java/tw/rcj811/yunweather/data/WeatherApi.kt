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

    private fun get(url: String): String {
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
            "&hourly=temperature_2m,precipitation_probability,weather_code,is_day,uv_index,visibility,dew_point_2m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset," +
            "uv_index_max,wind_speed_10m_max" +
            "&timezone=auto&timeformat=unixtime&forecast_days=8"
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
        val daily = (0 until minOf(8, dt.length())).map {
            Daily(dt.getLong(it), dc.n(it), dmax.d(it), dmin.d(it), dpop.n(it), sr.l(it), ss.l(it), duv.d(it), dw.d(it))
        }
        val air = try { fetchAir(lat, lon) } catch (e: Exception) { null }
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
