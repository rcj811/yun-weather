package tw.rcj811.yunweather.data

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

object Repository {

    /** 更新目前位置（若允許），回傳是否成功取得 */
    suspend fun updateGps(ctx: Context): Boolean {
        val store = CityStore(ctx)
        if (!store.useGps || !LocationHelper.hasPermission(ctx)) return false
        val loc = LocationHelper.current(ctx) ?: return false
        val name = LocationHelper.placeName(ctx, loc.latitude, loc.longitude)
            ?: TaiwanCities.all.minByOrNull {
                val dl = it.lat - loc.latitude; val dn = it.lon - loc.longitude; dl * dl + dn * dn
            }?.name
        store.setGps(loc.latitude, loc.longitude, name)
        return true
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
