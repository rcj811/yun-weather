package tw.rcj811.yunweather.data

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Repository {

    /** 更新目前位置（若允許），回傳是否成功取得 */
    suspend fun updateGps(ctx: Context): Boolean {
        val store = CityStore(ctx)
        if (!store.useGps || !LocationHelper.hasPermission(ctx)) return false
        val loc = LocationHelper.current(ctx) ?: return false
        // 在台灣：找出所在的鄉鎮市區，用該區的代表位置查天氣，
        // 這樣「目前位置」和手動加入的同一個區，天氣會完全一致
        val town = withContext(Dispatchers.Default) { TwTowns.locate(ctx, loc.latitude, loc.longitude) }
        if (town != null) {
            store.setGps(town.lat, town.lon, town.name)
            return true
        }
        val name = LocationHelper.placeName(ctx, loc.latitude, loc.longitude)
            ?: TaiwanCities.all.minByOrNull {
                val dl = it.lat - loc.latitude; val dn = it.lon - loc.longitude; dl * dl + dn * dn
            }?.name
        store.setGps(loc.latitude, loc.longitude, name)
        return true
    }

    /** 舊版用地名搜尋加入的地點（可能抓到同名的別處），若名稱對得上某個鄉鎮市區就改成正確位置 */
    suspend fun fixSavedPlaces(ctx: Context) = withContext(Dispatchers.Default) {
        val store = CityStore(ctx)
        val towns = TwTowns.all(ctx)
        var changed = false
        val fixed = store.saved().map { c ->
            if (!c.id.startsWith("geo_")) return@map c
            val base = c.name.substringBefore('（').trim()
            val county = c.name.substringAfter('（', "").substringBefore('）').replace('台', '臺')
            val t = towns.firstOrNull { it.town.dropLast(1) == base && (county.isEmpty() || it.county == county) }
                ?: towns.firstOrNull { it.town == base && (county.isEmpty() || it.county == county) }
            if (t != null) { changed = true; t.toCity() } else c
        }.distinctBy { it.id }
        if (changed) store.setSaved(fixed)
        changed
    }

    /** 下載所有城市天氣並存入快取；失敗的城市保留舊資料 */
    suspend fun refreshAll(ctx: Context, cities: List<City>): Map<String, Weather> = coroutineScope {
        val cache = WeatherCache(ctx)
        cities.map { c ->
            async {
                val w = try { WeatherApi.fetch(c.lat, c.lon).also { cache.put(c.id, it) } } catch (e: Exception) { null }
                c.id to (w ?: cache.get(c.id))
            }
        }.awaitAll().mapNotNull { (id, w) -> w?.let { id to it } }.toMap()
    }

    fun primary(ctx: Context): Pair<City, Weather?> {
        val c = CityStore(ctx).all().first()
        return c to WeatherCache(ctx).get(c.id)
    }
}
