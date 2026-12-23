package tw.rcj811.yunweather.data

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** 太陽與月亮位置（低精度天文公式，時間誤差約數分鐘），用來算攝影時段、月出月落與月相 */
object Astro {
    private const val RAD = PI / 180
    private const val TILT = 23.4397 * RAD

    private fun days(sec: Double) = sec / 86400.0 - 0.5 + 2440588 - 2451545

    private fun sunLon(d: Double): Double {
        val m = RAD * (357.5291 + 0.98560028 * d)
        return m + RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m) + 102.9372) + PI
    }

    /** 月亮黃經、黃緯 */
    private fun moon(d: Double): Pair<Double, Double> {
        val l = 218.316 + 13.176396 * d
        val m = RAD * (134.963 + 13.064993 * d)
        val f = RAD * (93.272 + 13.229350 * d)
        val e = RAD * (297.850 + 12.190749 * d)
        val ms = RAD * (357.5291 + 0.98560028 * d)
        val lon = l + 6.289 * sin(m) + 1.274 * sin(2 * e - m) + 0.658 * sin(2 * e) + 0.214 * sin(2 * m) - 0.186 * sin(ms) - 0.114 * sin(2 * f)
        return RAD * lon to RAD * (5.128 * sin(f) + 0.28 * sin(m + f) + 0.28 * sin(m - f))
    }

    private fun altitude(d: Double, lon: Double, lat: Double, eLon: Double, eLat: Double): Double {
        val ra = atan2(sin(eLon) * cos(TILT) - tan(eLat) * sin(TILT), cos(eLon))
        val dec = asin(sin(eLat) * cos(TILT) + cos(eLat) * sin(TILT) * sin(eLon))
        val h = RAD * (280.16 + 360.9856235 * d) + lon * RAD - ra
        return asin(sin(lat * RAD) * sin(dec) + cos(lat * RAD) * cos(dec) * cos(h)) / RAD
    }

    fun sunAltitude(sec: Double, lat: Double, lon: Double): Double { val d = days(sec); return altitude(d, lon, lat, sunLon(d), 0.0) }
    fun moonAltitude(sec: Double, lat: Double, lon: Double): Double { val d = days(sec); val (a, b) = moon(d); return altitude(d, lon, lat, a, b) }

    /** [from, to) 之間高度第一次由下往上（或由上往下）穿過 target 的時刻；沒有則為 null */
    private fun cross(from: Long, to: Long, target: Double, rising: Boolean, alt: (Double) -> Double): Long? {
        val step = 300
        var t = from
        var a = alt(t.toDouble()) - target
        while (t < to) {
            val b = alt((t + step).toDouble()) - target
            if ((rising && a < 0 && b >= 0) || (!rising && a >= 0 && b < 0)) return t + (step * (a / (a - b))).toLong()
            a = b; t += step
        }
        return null
    }

    fun sunAt(dayStart: Long, lat: Double, lon: Double, altitude: Double, rising: Boolean) =
        cross(dayStart, dayStart + 86400, altitude, rising) { sunAltitude(it, lat, lon) }

    fun moonrise(dayStart: Long, lat: Double, lon: Double) = cross(dayStart, dayStart + 86400, 0.13, true) { moonAltitude(it, lat, lon) }
    fun moonset(dayStart: Long, lat: Double, lon: Double) = cross(dayStart, dayStart + 86400, 0.13, false) { moonAltitude(it, lat, lon) }

    /** 0 = 新月、0.25 = 上弦、0.5 = 滿月、0.75 = 下弦 */
    fun phase(sec: Double): Double {
        val d = days(sec)
        val p = ((moon(d).first - sunLon(d)) / (2 * PI)) % 1.0
        return if (p < 0) p + 1 else p
    }

    /** 接下來的四個主要月相：(0..3 = 新月/上弦/滿月/下弦, 時刻) */
    fun nextPhases(from: Long): List<Pair<Int, Long>> {
        val out = mutableListOf<Pair<Int, Long>>()
        var t = from
        var q = (phase(t.toDouble()) * 4).toInt()
        while (out.size < 4 && t < from + 40 * 86400L) {
            t += 1800
            val n = (phase(t.toDouble()) * 4).toInt()
            if (n != q) { out += n to t; q = n }
        }
        return out
    }
}
