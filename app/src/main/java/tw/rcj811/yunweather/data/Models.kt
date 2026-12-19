package tw.rcj811.yunweather.data

import org.json.JSONArray
import org.json.JSONObject

data class City(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val isGps: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("lat", lat).put("lon", lon)

    companion object {
        fun fromJson(o: JSONObject) = City(o.getString("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"))
    }
}

data class Current(
    val time: Long,
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val code: Int,
    val isDay: Boolean,
    val windSpeed: Double,
    val windDir: Int,
    val windGust: Double,
    val pressure: Double,
    val cloud: Int,
    val precip: Double,
)

data class Hourly(val time: Long, val temp: Double, val pop: Int, val code: Int, val isDay: Boolean)

data class Daily(
    val date: Long,
    val code: Int,
    val tMax: Double,
    val tMin: Double,
    val pop: Int,
    val sunrise: Long,
    val sunset: Long,
    val uvMax: Double,
    val windMax: Double,
)

data class Air(val aqi: Int, val pm25: Double, val pm10: Double)

data class Weather(
    val fetchedAt: Long,
    val utcOffset: Int,
    val current: Current,
    val hourly: List<Hourly>,
    val daily: List<Daily>,
    val uv: Double,
    val visibilityKm: Double,
    val dewPoint: Double,
    val air: Air?,
) {
    val today: Daily? get() = daily.firstOrNull()

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("fetchedAt", fetchedAt).put("utcOffset", utcOffset).put("uv", uv).put("vis", visibilityKm).put("dew", dewPoint)
        val c = current
        o.put(
            "current", JSONObject()
                .put("time", c.time).put("temp", c.temp).put("feels", c.feels).put("hum", c.humidity).put("code", c.code)
                .put("isDay", c.isDay).put("ws", c.windSpeed).put("wd", c.windDir).put("wg", c.windGust)
                .put("p", c.pressure).put("cloud", c.cloud).put("precip", c.precip)
        )
        o.put("hourly", JSONArray().apply {
            hourly.forEach { put(JSONObject().put("t", it.time).put("temp", it.temp).put("pop", it.pop).put("code", it.code).put("d", it.isDay)) }
        })
        o.put("daily", JSONArray().apply {
            daily.forEach {
                put(
                    JSONObject().put("t", it.date).put("code", it.code).put("max", it.tMax).put("min", it.tMin).put("pop", it.pop)
                        .put("sr", it.sunrise).put("ss", it.sunset).put("uv", it.uvMax).put("wm", it.windMax)
                )
            }
        })
        air?.let { o.put("air", JSONObject().put("aqi", it.aqi).put("pm25", it.pm25).put("pm10", it.pm10)) }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Weather {
            val c = o.getJSONObject("current")
            val cur = Current(
                c.getLong("time"), c.getDouble("temp"), c.getDouble("feels"), c.getInt("hum"), c.getInt("code"),
                c.getBoolean("isDay"), c.getDouble("ws"), c.getInt("wd"), c.getDouble("wg"), c.getDouble("p"),
                c.getInt("cloud"), c.getDouble("precip"),
            )
            val ha = o.getJSONArray("hourly")
            val hourly = (0 until ha.length()).map {
                val h = ha.getJSONObject(it)
                Hourly(h.getLong("t"), h.getDouble("temp"), h.getInt("pop"), h.getInt("code"), h.getBoolean("d"))
            }
            val da = o.getJSONArray("daily")
            val daily = (0 until da.length()).map {
                val d = da.getJSONObject(it)
                Daily(
                    d.getLong("t"), d.getInt("code"), d.getDouble("max"), d.getDouble("min"), d.getInt("pop"),
                    d.getLong("sr"), d.getLong("ss"), d.getDouble("uv"), d.getDouble("wm"),
                )
            }
            val air = o.optJSONObject("air")?.let { Air(it.getInt("aqi"), it.getDouble("pm25"), it.getDouble("pm10")) }
            return Weather(
                o.getLong("fetchedAt"), o.getInt("utcOffset"), cur, hourly, daily,
                o.getDouble("uv"), o.getDouble("vis"), o.getDouble("dew"), air,
            )
        }
    }
}
