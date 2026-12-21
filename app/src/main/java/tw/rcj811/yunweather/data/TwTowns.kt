package tw.rcj811.yunweather.data

import android.content.Context
import org.json.JSONArray

/**
 * 全台 368 個鄉鎮市區（內政部鄉鎮市區界線開放資料，經 taiwan-atlas 簡化，MIT 授權）。
 * 用來：1) 搜尋時直接找到正確的行政區；2) 判斷 GPS 位置在哪一區。
 */
object TwTowns {
    class Town(val county: String, val town: String, val lat: Double, val lon: Double, val rings: List<FloatArray>) {
        val name get() = "$county $town"
        val id get() = "town_$county$town"
        fun toCity(isGps: Boolean = false) = City(if (isGps) "gps" else id, name, lat, lon, isGps)

        private val minX = rings.minOf { r -> (0 until r.size / 2).minOf { r[it * 2] } }
        private val maxX = rings.maxOf { r -> (0 until r.size / 2).maxOf { r[it * 2] } }
        private val minY = rings.minOf { r -> (0 until r.size / 2).minOf { r[it * 2 + 1] } }
        private val maxY = rings.maxOf { r -> (0 until r.size / 2).maxOf { r[it * 2 + 1] } }

        fun contains(lon: Double, lat: Double): Boolean {
            if (lon < minX || lon > maxX || lat < minY || lat > maxY) return false
            return rings.any { r ->
                var c = false
                val n = r.size / 2
                var j = n - 1
                for (i in 0 until n) {
                    val xi = r[i * 2]; val yi = r[i * 2 + 1]; val xj = r[j * 2]; val yj = r[j * 2 + 1]
                    if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) c = !c
                    j = i
                }
                c
            }
        }
    }

    @Volatile private var cache: List<Town>? = null

    fun all(ctx: Context): List<Town> {
        cache?.let { return it }
        synchronized(this) {
            cache?.let { return it }
            val text = ctx.assets.open("tw_towns.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val list = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ra = o.getJSONArray("r")
                val rings = (0 until ra.length()).map { k ->
                    val r = ra.getJSONArray(k)
                    FloatArray(r.length()) { r.getDouble(it).toFloat() }
                }
                Town(o.getString("c"), o.getString("t"), o.getDouble("la"), o.getDouble("lo"), rings)
            }
            cache = list
            return list
        }
    }

    /** GPS 位置在哪一個鄉鎮市區；不在台灣則回傳 null */
    fun locate(ctx: Context, lat: Double, lon: Double): Town? = all(ctx).firstOrNull { it.contains(lon, lat) }

    private fun norm(s: String) = s.replace('台', '臺').replace(" ", "")

    /** 搜尋鄉鎮市區：「鼓山」「鼓山區」「高雄鼓山」「台北大安」都找得到 */
    fun search(ctx: Context, q: String): List<Town> {
        val k = norm(q.trim())
        if (k.isEmpty()) return emptyList()
        return all(ctx).filter { t ->
            val full = norm(t.county + t.town)
            val bare = t.town.dropLast(1)                     // 去掉 區/鄉/鎮/市
            full.contains(k) || norm(t.town).contains(k) || k.contains(bare) && k.contains(norm(t.county).dropLast(1))
        }.sortedBy { t -> if (t.town.startsWith(k) || norm(t.town).startsWith(k)) 0 else 1 }
    }
}
