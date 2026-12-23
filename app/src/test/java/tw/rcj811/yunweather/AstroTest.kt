package tw.rcj811.yunweather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.rcj811.yunweather.data.Astro
import tw.rcj811.yunweather.data.Hourly
import tw.rcj811.yunweather.data.Insights

class AstroTest {
    private val day = 1797955200L          // 2026-12-23 00:00 Taipei
    private val lat = 24.14; private val lon = 120.66
    private fun near(h: Int, m: Int, t: Long?, tol: Int) = assertTrue("expected $h:$m got ${t?.let { (it - day) / 60 }} min", t != null && Math.abs((t - day) / 60 - (h * 60 + m)) <= tol)

    @Test fun sunTimes() {
        near(6, 36, Astro.sunAt(day, lat, lon, -0.833, true), 3)
        near(17, 15, Astro.sunAt(day, lat, lon, -0.833, false), 3)
        near(6, 21, Astro.sunAt(day, lat, lon, -4.0, true), 3)
        near(17, 49, Astro.sunAt(day, lat, lon, -8.0, false), 6)
    }
    @Test fun moon() {
        near(16, 16, Astro.moonrise(day, lat, lon), 12)
        val full = Astro.nextPhases(day).first { it.first == 2 }.second
        assertEquals(1798075680.0, full.toDouble(), 7200.0)   // full moon 2026-12-24 01:28 UTC
    }
    @Test fun advice() {
        val dry = (6..17).map { Hourly(day + it * 3600, 25.0, 5, 1, true, feels = 25.0, hum = 60, wg = 15.0, uv = 4.0) }
        assertTrue(Insights.activities(dry, emptyList(), false).filter { it.name != "海邊戲水" }.all { it.level == Insights.Level.GOOD })
        assertTrue(Insights.activities(dry.map { it.copy(precip = 2.0, pop = 90, code = 63) }, emptyList(), false).all { it.level == Insights.Level.BAD })
        assertEquals(63, Insights.mainCode(dry.mapIndexed { i, h -> if (i < 3) h.copy(code = 63) else h }))
    }
}
