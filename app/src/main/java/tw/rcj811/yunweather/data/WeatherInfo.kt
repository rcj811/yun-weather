package tw.rcj811.yunweather.data

import tw.rcj811.yunweather.R
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

enum class Kind { CLEAR, MOSTLY_CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, THUNDER, SNOW }

enum class Anim { SUN, STARS, CLOUDS, FOG, DRIZZLE, RAIN, HEAVY_RAIN, THUNDER, SNOW, STORM, GLITTER, LIGHT_RAIN }

/** 每種天氣的背景場景：圖片、太陽/月亮位置、動畫、配色 */
enum class Scene(
    val hero: Int,
    val widget: Int,
    val sunX: Float,
    val sunY: Float,
    val hasSun: Boolean,
    val night: Boolean,
    val bg: Long,
    val accent: Long,
    /** 分層場景（天空／雲／前景），雲那層會慢慢飄；0 = 只有單張圖 */
    val back: Int = 0,
    val clouds: Int = 0,
    val front: Int = 0,
) {
    CLEAR_DAY(R.drawable.scene_clear_day, R.drawable.wscene_clear_day, 0.66f, 0.27f, true, false, 0xFF0D1F33, 0xFFFFE6B0, R.drawable.layer_clear_day_back, R.drawable.layer_clear_day_clouds, R.drawable.layer_clear_day_front),
    CLEAR_DUSK(R.drawable.scene_clear_dusk, R.drawable.wscene_clear_dusk, 0.52f, 0.55f, true, false, 0xFF1C1208, 0xFFFF9D4D),
    CLEAR_NIGHT(R.drawable.scene_clear_night, R.drawable.wscene_clear_night, 0.72f, 0.18f, false, true, 0xFF04060C, 0xFFB9C8FF, R.drawable.layer_clear_night_back, R.drawable.layer_clear_night_clouds, R.drawable.layer_clear_night_front),
    PARTLY_DAY(R.drawable.scene_partly_day, R.drawable.wscene_partly_day, 0.30f, 0.22f, true, false, 0xFF0F2134, 0xFFFFE6B0, R.drawable.layer_partly_day_back, R.drawable.layer_partly_day_clouds, R.drawable.layer_partly_day_front),
    PARTLY_NIGHT(R.drawable.scene_partly_night, R.drawable.wscene_partly_night, 0.42f, 0.24f, false, true, 0xFF0B0812, 0xFFD9C8FF, R.drawable.layer_partly_night_back, R.drawable.layer_partly_night_clouds, R.drawable.layer_partly_night_front),
    CLOUDY_DAY(R.drawable.scene_cloudy_day, R.drawable.wscene_cloudy_day, 0.5f, 0.1f, false, false, 0xFF15181D, 0xFFC9D3DE, R.drawable.layer_cloudy_day_back, R.drawable.layer_cloudy_day_clouds, R.drawable.layer_cloudy_day_front),
    CLOUDY_NIGHT(R.drawable.scene_cloudy_night, R.drawable.wscene_cloudy_night, 0.5f, 0.1f, false, true, 0xFF080A10, 0xFF97A6C2, R.drawable.layer_cloudy_night_back, R.drawable.layer_cloudy_night_clouds, R.drawable.layer_cloudy_night_front),
    FOG(R.drawable.scene_fog, R.drawable.wscene_fog, 0.5f, 0.1f, false, false, 0xFF1B2024, 0xFFD5DCE2),
    RAIN_DAY(R.drawable.scene_rain_day, R.drawable.wscene_rain_day, 0.5f, 0.1f, false, false, 0xFF12171E, 0xFF8EC5FF),
    RAIN_NIGHT(R.drawable.scene_rain_night, R.drawable.wscene_rain_night, 0.5f, 0.1f, false, true, 0xFF06080D, 0xFF7FB2F0),
    THUNDER(R.drawable.scene_thunder_dark, R.drawable.wscene_thunder, 0.5f, 0.1f, false, false, 0xFF110F1C, 0xFFC7B8FF),
    SNOW(R.drawable.scene_snow, R.drawable.wscene_snow, 0.5f, 0.1f, false, false, 0xFF19222C, 0xFFE6F0FA),
    TYPHOON(R.drawable.scene_typhoon, R.drawable.wscene_typhoon, 0.5f, 0.1f, false, true, 0xFF0C1113, 0xFF9EC9FF),
}

object WeatherInfo {

    fun kind(code: Int): Kind = when (code) {
        0 -> Kind.CLEAR
        1 -> Kind.MOSTLY_CLEAR
        2 -> Kind.PARTLY
        3 -> Kind.CLOUDY
        45, 48 -> Kind.FOG
        51, 53, 55, 56, 57 -> Kind.DRIZZLE
        61, 80 -> Kind.RAIN
        63, 66, 81 -> Kind.RAIN
        65, 67, 82 -> Kind.HEAVY_RAIN
        71, 73, 75, 77, 85, 86 -> Kind.SNOW
        95, 96, 99 -> Kind.THUNDER
        else -> Kind.CLOUDY
    }

    fun text(code: Int): String = when (code) {
        0 -> "晴天"
        1 -> "晴時多雲"
        2 -> "多雲"
        3 -> "陰天"
        45 -> "起霧"
        48 -> "霧淞"
        51 -> "毛毛雨"
        53 -> "毛毛雨"
        55 -> "較密毛毛雨"
        56, 57 -> "凍毛毛雨"
        61 -> "小雨"
        63 -> "中雨"
        65 -> "大雨"
        66, 67 -> "凍雨"
        71 -> "小雪"
        73 -> "中雪"
        75 -> "大雪"
        77 -> "霰"
        80 -> "短暫陣雨"
        81 -> "陣雨"
        82 -> "豪大雨"
        85, 86 -> "陣雪"
        95 -> "雷陣雨"
        96, 99 -> "雷雨伴冰雹"
        else -> "多雲"
    }

    fun icon(code: Int, isDay: Boolean): Int = when (kind(code)) {
        Kind.CLEAR -> if (isDay) R.drawable.ic_w_sun else R.drawable.ic_w_moon
        Kind.MOSTLY_CLEAR -> if (isDay) R.drawable.ic_w_sun_few else R.drawable.ic_w_moon_few
        Kind.PARTLY -> if (isDay) R.drawable.ic_w_sun_cloud else R.drawable.ic_w_moon_cloud
        Kind.CLOUDY -> R.drawable.ic_w_cloud
        Kind.FOG -> R.drawable.ic_w_fog
        Kind.DRIZZLE -> R.drawable.ic_w_drizzle
        Kind.RAIN -> R.drawable.ic_w_rain
        Kind.HEAVY_RAIN -> R.drawable.ic_w_heavy
        Kind.THUNDER -> R.drawable.ic_w_thunder
        Kind.SNOW -> R.drawable.ic_w_snow
    }

    /** 現在的天氣圖示；颱風／強風時用颱風標誌 */
    fun iconNow(w: Weather): Int = if (isStorm(w.current)) R.drawable.ic_w_typhoon else icon(w.current.code, w.current.isDay)

    /** 陣風達 75 公里/時（約 9 級）或平均風速 50 公里/時以上，視為颱風／強風 */
    fun isStorm(c: Current) = c.windGust >= 75 || c.windSpeed >= 50

    fun scene(w: Weather): Scene {
        val c = w.current
        if (isStorm(c)) return Scene.TYPHOON
        val k = kind(c.code)
        val today = w.today
        val now = System.currentTimeMillis() / 1000
        val dusk = today != null && (kotlin.math.abs(now - today.sunset) < 3000 || kotlin.math.abs(now - today.sunrise) < 2400)
        return when (k) {
            Kind.CLEAR, Kind.MOSTLY_CLEAR -> when { dusk -> Scene.CLEAR_DUSK; c.isDay -> Scene.CLEAR_DAY; else -> Scene.CLEAR_NIGHT }
            Kind.PARTLY -> when { dusk -> Scene.CLEAR_DUSK; c.isDay -> Scene.PARTLY_DAY; else -> Scene.PARTLY_NIGHT }
            Kind.CLOUDY -> if (c.isDay) Scene.CLOUDY_DAY else Scene.CLOUDY_NIGHT
            Kind.FOG -> Scene.FOG
            Kind.DRIZZLE, Kind.RAIN, Kind.HEAVY_RAIN -> if (c.isDay) Scene.RAIN_DAY else Scene.RAIN_NIGHT
            Kind.THUNDER -> Scene.THUNDER
            Kind.SNOW -> Scene.SNOW
        }
    }

    /** 圖卡上要疊加的動畫 */
    fun anims(scene: Scene, code: Int): List<Anim> {
        val l = mutableListOf<Anim>()
        if (scene == Scene.TYPHOON) return listOf(Anim.STORM)
        if (scene.hasSun) l.add(Anim.SUN)
        if (scene == Scene.CLEAR_DUSK) l.add(Anim.GLITTER)
        if (scene == Scene.CLEAR_NIGHT || scene == Scene.PARTLY_NIGHT) l.add(Anim.STARS)
        when (kind(code)) {
            Kind.PARTLY, Kind.MOSTLY_CLEAR, Kind.CLOUDY -> l.add(Anim.CLOUDS)
            Kind.FOG -> l.add(Anim.FOG)
            Kind.DRIZZLE -> { l.add(Anim.CLOUDS); l.add(Anim.DRIZZLE) }
            Kind.RAIN -> { l.add(Anim.CLOUDS); l.add(Anim.RAIN) }
            Kind.HEAVY_RAIN -> { l.add(Anim.CLOUDS); l.add(Anim.HEAVY_RAIN) }
            Kind.THUNDER -> { l.add(Anim.LIGHT_RAIN); l.add(Anim.THUNDER) }
            Kind.SNOW -> l.add(Anim.SNOW)
            Kind.CLEAR -> {}
        }
        return l
    }

    /** 測試/展示用：依場景名稱給一組代表天氣代碼 */
    fun demoCode(scene: Scene): Int = when (scene) {
        Scene.CLEAR_DAY, Scene.CLEAR_NIGHT, Scene.CLEAR_DUSK -> 0
        Scene.PARTLY_DAY, Scene.PARTLY_NIGHT -> 2
        Scene.CLOUDY_DAY, Scene.CLOUDY_NIGHT -> 3
        Scene.FOG -> 45
        Scene.RAIN_DAY, Scene.RAIN_NIGHT -> 63
        Scene.THUNDER -> 95
        Scene.SNOW -> 73
        Scene.TYPHOON -> 82
    }

    /** 桌面小工具動畫畫格組 */
    fun widgetSet(scene: Scene, code: Int): String = when (scene) {
        Scene.CLEAR_DAY -> "sun"
        Scene.CLEAR_DUSK -> "dusk"
        Scene.CLEAR_NIGHT -> "night"
        Scene.PARTLY_NIGHT -> "nightp"
        Scene.PARTLY_DAY -> "partly"
        Scene.CLOUDY_DAY -> "cloudy"
        Scene.SNOW -> "snow"
        Scene.CLOUDY_NIGHT -> "cloudyn"
        Scene.FOG -> "fog"
        Scene.RAIN_DAY -> if (kind(code) == Kind.HEAVY_RAIN) "heavy" else "rain"
        Scene.RAIN_NIGHT -> "heavy"
        Scene.THUNDER -> "thunder"
        Scene.TYPHOON -> "typhoon"
    }

    fun conditionText(w: Weather): String = if (isStorm(w.current)) "颱風／強風" else text(w.current.code)

    fun deg(t: Double) = "${t.roundToInt()}°"

    fun cal(epochSec: Long, offset: Int): Calendar {
        val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        c.timeInMillis = (epochSec + offset) * 1000
        return c
    }

    fun hhmm(epochSec: Long, offset: Int): String {
        val c = cal(epochSec, offset)
        return String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    fun hourLabel(epochSec: Long, offset: Int): String {
        val h = cal(epochSec, offset).get(Calendar.HOUR_OF_DAY)
        return "${h}時"
    }

    private val weekNames = arrayOf("週日", "週一", "週二", "週三", "週四", "週五", "週六")

    fun dayLabel(index: Int, epochSec: Long, offset: Int): String = when (index) {
        0 -> "今天"
        1 -> "明天"
        else -> weekNames[cal(epochSec, offset).get(Calendar.DAY_OF_WEEK) - 1]
    }

    fun dateLabel(epochSec: Long, offset: Int): String {
        val c = cal(epochSec, offset)
        return "${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.DAY_OF_MONTH)}"
    }

    fun windDirName(deg: Int): String {
        val names = arrayOf("北", "東北", "東", "東南", "南", "西南", "西", "西北")
        return names[(((deg % 360) + 22.5) / 45).toInt() % 8]
    }

    /** 風速級數（蒲福風級） */
    fun beaufort(kmh: Double): Int {
        val limits = doubleArrayOf(1.0, 6.0, 12.0, 20.0, 29.0, 39.0, 50.0, 62.0, 75.0, 89.0, 103.0, 118.0)
        return limits.indexOfFirst { kmh < it }.let { if (it < 0) 12 else it }
    }

    data class AqiLevel(val name: String, val color: Long, val advice: String)

    fun aqiLevel(aqi: Int): AqiLevel = when {
        aqi <= 50 -> AqiLevel("良好", 0xFF4CD07D, "空氣品質良好，適合戶外活動")
        aqi <= 100 -> AqiLevel("普通", 0xFFF2D14B, "極少數敏感族群請留意")
        aqi <= 150 -> AqiLevel("對敏感族群不健康", 0xFFFF9A3D, "敏感族群建議減少戶外活動")
        aqi <= 200 -> AqiLevel("對所有族群不健康", 0xFFF2545B, "建議減少戶外活動，外出戴口罩")
        aqi <= 300 -> AqiLevel("非常不健康", 0xFFA45BD6, "請避免戶外活動")
        else -> AqiLevel("危害", 0xFF8C1C3A, "請留在室內")
    }

    fun uvLevel(uv: Double): String = when {
        uv < 3 -> "低量級"
        uv < 6 -> "中量級"
        uv < 8 -> "高量級"
        uv < 11 -> "過量級"
        else -> "危險級"
    }

    /** 月齡 0..1（0=新月, 0.5=滿月） */
    fun moonPhase(epochMs: Long): Double = Astro.phase(epochMs / 1000.0)

    fun moonName(p: Double): String = when {
        p < 0.03 || p > 0.97 -> "新月"
        p < 0.22 -> "眉月"
        p < 0.28 -> "上弦月"
        p < 0.47 -> "盈凸月"
        p < 0.53 -> "滿月"
        p < 0.72 -> "虧凸月"
        p < 0.78 -> "下弦月"
        else -> "殘月"
    }

    fun moonIllumination(p: Double) = ((1 - cos(2 * PI * p)) / 2 * 100).roundToInt()

    /** 今日天氣一句話摘要 */
    fun summary(w: Weather): String {
        val d = w.today ?: return text(w.current.code)
        val sb = StringBuilder()
        val nowTxt = text(w.current.code)
        // only what is still ahead counts: the next 9 hours, not the whole calendar day
        val ahead = Insights.fromNow(w, 10).drop(1)
        val next = if (ahead.size >= 4) Insights.mainCode(ahead) else d.code
        val drizzleButDry = next in 51..57 && ahead.isNotEmpty() && ahead.maxOf { it.pop } < 20
        if (kind(next) == kind(w.current.code) || drizzleButDry) sb.append("目前${nowTxt}，接下來變化不大")
        else sb.append("目前${nowTxt}，接下來轉${text(next)}")
        sb.append("。今天氣溫 ${d.tMin.roundToInt()}～${d.tMax.roundToInt()}°C")
        if (d.pop >= 10) sb.append("，降雨機率 ${d.pop}%")
        sb.append("。")
        val rainHour = w.hourly.drop(1).take(12).firstOrNull { it.pop >= 60 }
        if (rainHour != null && kind(w.current.code) !in listOf(Kind.RAIN, Kind.HEAVY_RAIN, Kind.DRIZZLE, Kind.THUNDER)) {
            sb.append("${hourLabel(rainHour.time, w.utcOffset)}起可能下雨，出門記得帶傘。")
        }
        sb.append("吹${windDirName(w.current.windDir)}風，風速每小時 ${w.current.windSpeed.roundToInt()} 公里")
        if (w.current.windGust > 40) sb.append("，陣風可達 ${w.current.windGust.roundToInt()} 公里")
        sb.append("。")
        if (isStorm(w.current)) sb.append("風雨很大，請避免外出、遠離海邊與山區，注意安全。")
        if (d.tMax - d.tMin >= 8) sb.append("日夜溫差大，注意保暖。")
        if (d.uvMax >= 8) sb.append("紫外線${uvLevel(d.uvMax)}，記得防曬。")
        return sb.toString()
    }

    fun floorDiv(a: Double) = floor(a)
}
