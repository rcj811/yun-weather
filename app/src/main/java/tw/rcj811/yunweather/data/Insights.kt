package tw.rcj811.yunweather.data

import kotlin.math.roundToInt

/** 把天氣數字變成看得懂的建議 */
object Insights {
    enum class Level { GOOD, OK, BAD }
    data class Verdict(val name: String, val level: Level, val reason: String)

    fun hour(t: Long, offset: Int) = (((t + offset) % 86400) / 3600).toInt()
    fun dayStart(t: Long, offset: Int) = (t + offset) / 86400 * 86400 - offset

    /** 某一天的逐時資料 */
    fun ofDay(w: Weather, date: Long): List<Hourly> {
        val s = dayStart(date, w.utcOffset)
        return w.all.filter { it.time >= s && it.time < s + 86400 }
    }

    /** 從現在這個小時開始 */
    fun fromNow(w: Weather, count: Int, now: Long = System.currentTimeMillis() / 1000): List<Hourly> =
        w.all.filter { it.time > now - 3600 }.take(count)

    private fun isWet(code: Int) = code >= 51

    /** 一段時間的代表天氣：有兩小時以上下雨就用最嚴重的雨，否則用最常出現的 */
    fun mainCode(hs: List<Hourly>): Int {
        val wet = hs.filter { isWet(it.code) }
        if (wet.size >= 2) return wet.maxOf { it.code }
        val dry = hs.filter { !isWet(it.code) }
        return (dry.ifEmpty { hs }).groupingBy { it.code }.eachCount().maxByOrNull { it.value }?.key ?: 2
    }

    data class Part(val name: String, val hours: List<Hourly>)

    fun parts(hs: List<Hourly>, offset: Int): List<Part> = listOf(
        Part("凌晨", hs.filter { hour(it.time, offset) in 0..5 }), Part("早上", hs.filter { hour(it.time, offset) in 6..11 }),
        Part("下午", hs.filter { hour(it.time, offset) in 12..17 }), Part("晚上", hs.filter { hour(it.time, offset) in 18..23 }),
    ).filter { it.hours.isNotEmpty() }

    fun dayOutlook(d: Daily, hs: List<Hourly>): String {
        val sb = StringBuilder("主要是${WeatherInfo.text(d.code)}，氣溫 ${d.tMin.roundToInt()}～${d.tMax.roundToInt()}°C")
        if (hs.isNotEmpty()) sb.append("，平均濕度約 ${hs.map { it.hum }.average().roundToInt()}%")
        sb.append("。降雨機率 ${d.pop}%")
        val mm = hs.sumOf { it.precip }
        if (mm >= 0.5) sb.append("，預估雨量約 ${String.format("%.1f", mm)} 毫米")
        sb.append("。")
        if (hs.isNotEmpty()) {
            val windy = hs.maxByOrNull { it.ws }!!
            sb.append("最大風速每小時 ${windy.ws.roundToInt()} 公里，${WeatherInfo.windDirName(windy.wd)}風。")
        }
        if (d.pop >= 50) sb.append("出門記得帶傘。")
        if (d.tMax - d.tMin >= 8) sb.append("日夜溫差大，早晚加件外套。")
        return sb.toString()
    }

    fun weekOutlook(days: List<Daily>, offset: Int): String {
        if (days.isEmpty()) return ""
        fun name(d: Daily) = WeatherInfo.dayLabel(days.indexOf(d), d.date, offset)
        val rainy = days.filter { it.pop >= 50 }
        val sb = StringBuilder("接下來 ${days.size} 天氣溫 ${days.minOf { it.tMin }.roundToInt()}～${days.maxOf { it.tMax }.roundToInt()}°C。")
        sb.append(
            when {
                rainy.isEmpty() -> "下雨的機會不大。"
                rainy.size >= days.size - 1 -> "幾乎每天都可能下雨。"
                else -> rainy.take(3).joinToString("、") { name(it) } + (if (rainy.size > 3) "等 ${rainy.size} 天" else "") + "比較可能下雨。"
            }
        )
        for (i in 1 until days.size) {
            val drop = days[i - 1].tMax - days[i].tMax
            if (drop >= 5) { sb.append("${name(days[i])}明顯變冷，高溫少 ${drop.roundToInt()} 度。"); break }
        }
        return sb.toString()
    }

    /** 0 = 短袖、1 = 長袖、2 = 外套、3 = 厚外套 */
    fun clothesLevel(feelsLow: Double, feelsHigh: Double): Int { val f = (feelsLow + feelsHigh * 2) / 3; return when { f >= 25 -> 0; f >= 20 -> 1; f >= 14 -> 2; else -> 3 } }

    fun clothes(feelsLow: Double, feelsHigh: Double): String {
        val base = when (clothesLevel(feelsLow, feelsHigh)) {
            0 -> "短袖就可以"
            1 -> "薄長袖，或短袖加薄外套"
            2 -> "長袖加外套"
            else -> "厚外套，建議多穿一層"
        }
        return base + if (feelsHigh - feelsLow >= 8 && clothesLevel(feelsLow, feelsHigh) < 3) "；早晚偏涼，外套帶著" else ""
    }

    fun comfort(feels: Double, hum: Int, dew: Double): Pair<Level, String> = when {
        feels >= 36 -> Level.BAD to "非常悶熱，小心中暑"
        dew >= 24 -> Level.BAD to "悶熱黏膩"
        feels >= 31 -> Level.OK to "偏熱，多補充水分"
        dew >= 20 -> Level.OK to "有點悶"
        feels < 10 -> Level.BAD to "寒冷，注意保暖"
        feels < 16 -> Level.OK to if (hum >= 85) "濕冷" else "偏涼"
        hum >= 90 -> Level.OK to "潮濕，衣物不易乾"
        hum < 40 -> Level.OK to "乾燥，注意保濕"
        else -> Level.GOOD to "舒適"
    }

    fun drive(h: Hourly): Pair<Level, String> = when {
        h.code >= 95 -> Level.BAD to "雷雨"
        h.precip >= 5 -> Level.BAD to "大雨，視線差"
        h.vis < 1000 -> Level.BAD to "濃霧，能見度低"
        h.wg >= 62 -> Level.BAD to "強陣風"
        h.precip >= 0.5 -> Level.OK to "路面濕滑"
        h.vis < 4000 -> Level.OK to "能見度較差"
        h.wg >= 45 -> Level.OK to "風大"
        else -> Level.GOOD to "良好"
    }

    /** hs：評估時段（白天）；night：當晚的時段，給觀星用；rainLater：隔天會不會下雨，給洗車用 */
    fun activities(hs: List<Hourly>, night: List<Hourly>, rainLater: Boolean): List<Verdict> {
        if (hs.isEmpty()) return emptyList()
        val thunder = hs.any { it.code >= 95 }
        val mm = hs.sumOf { it.precip }
        val pop = hs.maxOf { it.pop }
        val wet = mm >= 1.0 || pop >= 60
        val maybe = pop >= 30 || mm >= 0.2
        val hot = hs.maxOf { it.feels }
        val cold = hs.minOf { it.feels }
        val gust = hs.maxOf { it.wg }
        val hum = hs.map { it.hum }.average()
        val vis = hs.minOf { it.vis }
        fun rate(name: String, good: String, bad: List<Pair<Boolean, String>>, ok: List<Pair<Boolean, String>>): Verdict {
            (listOf(thunder to "有雷雨") + bad).firstOrNull { it.first }?.let { return Verdict(name, Level.BAD, it.second) }
            ok.firstOrNull { it.first }?.let { return Verdict(name, Level.OK, it.second) }
            return Verdict(name, Level.GOOD, good)
        }
        val rain = wet to "可能會下雨"
        val drizzle = maybe to "有機會飄雨，帶傘備用"
        val out = mutableListOf(
            rate("跑步", "天氣合適", listOf(rain, (hot >= 37) to "太熱，容易中暑", (gust >= 60) to "風太大"), listOf(drizzle, (hot >= 31) to "偏熱，多補水", (cold < 10) to "偏冷，先暖身")),
            rate("騎車", "天氣合適", listOf(rain, (gust >= 50) to "陣風太強", (vis < 1000) to "霧太濃"), listOf(drizzle, (gust >= 35) to "風有點大", (hot >= 33) to "偏熱，多補水")),
            rate("登山健行", "天氣合適", listOf(rain, (gust >= 55) to "山區風太大"), listOf(drizzle, (vis < 5000) to "可能有霧", (hot >= 32) to "偏熱，多帶水", (cold < 10) to "山上更冷，加衣服")),
            rate("野餐露營", "天氣合適", listOf(rain, (gust >= 45) to "風太大"), listOf(drizzle, (hot >= 32) to "偏熱，找遮蔭", (cold < 13) to "偏冷，注意保暖")),
            rate("曬衣服", "乾得快", listOf(rain), listOf(drizzle, (hum >= 85) to "濕氣重，不容易乾")),
            rate("洗車", "近期不太會下雨", listOf(rain), listOf(rainLater to "隔天可能會下雨", drizzle)),
            rate("海邊戲水", "天氣合適", listOf(rain, (gust >= 45) to "風浪大，危險", (hot < 25) to "太冷了"), listOf(drizzle, (hot < 29) to "水溫偏涼", (hs.maxOf { it.uv } >= 8) to "紫外線強，注意防曬")),
        )
        if (night.isNotEmpty()) {
            val cl = night.map { it.cloud }.average()
            out += when {
                cl >= 65 -> Verdict("觀星", Level.BAD, "晚上雲太多")
                cl >= 35 -> Verdict("觀星", Level.OK, "晚上部分有雲")
                else -> Verdict("觀星", Level.GOOD, "晚上天空清朗")
            }
        }
        return out
    }

    fun uvAdvice(maxUv: Double): String = when {
        maxUv < 3 -> "曬傷風險低，不用特別防曬。"
        maxUv < 6 -> "外出建議擦防曬、戴帽子。"
        maxUv < 8 -> "紫外線強，請擦防曬並盡量走陰影處。"
        else -> "紫外線很強，中午前後避免長時間曝曬。"
    }

    fun waveText(m: Double): String = when {
        m < 0.5 -> "海面平靜"
        m < 1.25 -> "小浪"
        m < 2.5 -> "中浪，戲水要小心"
        m < 4.0 -> "大浪，請勿下水"
        else -> "巨浪，請遠離海邊"
    }
}
