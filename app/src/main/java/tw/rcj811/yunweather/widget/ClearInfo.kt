package tw.rcj811.yunweather.widget

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.text.format.DateFormat
import java.util.Calendar
import java.util.Locale

/** 透明時鐘額外顯示的東西：下一個節日、下一個鬧鐘、剩餘空間、可用記憶體、電池溫度（空字串 = 不顯示） */
data class ClearInfo(val holiday: String, val alarm: String, val storage: String, val memory: String, val battery: String) {
    companion object {
        val STRESS = ClearInfo("12/25 行憲紀念日", "週二 10:45", "1024.0GB", "15.95GB", "-10°C")

        fun read(ctx: Context): ClearInfo {
            val app = ctx.applicationContext
            fun safe(f: () -> String) = runCatching(f).getOrDefault("")
            return ClearInfo(
                holiday = safe { Holidays.next(Calendar.getInstance()) },
                alarm = safe { alarm(app) },
                storage = safe { String.format(Locale.US, "%.1fGB", StatFs(Environment.getDataDirectory().path).availableBytes / 1e9) },
                memory = safe {
                    val mi = ActivityManager.MemoryInfo()
                    (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
                    String.format(Locale.US, "%.2fGB", mi.availMem / 1073741824.0)
                },
                battery = safe {
                    val t = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
                    if (t == Int.MIN_VALUE) "" else "${Math.round(t / 10f)}°C"
                },
            )
        }

        private fun alarm(app: Context): String {
            val next = (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock ?: return ""
            val c = Calendar.getInstance().apply { timeInMillis = next.triggerTime }
            val day = "週" + "日一二三四五六"[c.get(Calendar.DAY_OF_WEEK) - 1]
            return day + " " + DateFormat.format(if (DateFormat.is24HourFormat(app)) "HH:mm" else "h:mm", c)
        }
    }
}

/** 台灣的國定假日與民俗節日；農曆節日用核對過的日期表（到 2050 年） */
object Holidays {
    private val solar = mapOf(
        101 to "元旦", 228 to "和平紀念日", 404 to "兒童節", 501 to "勞動節", 928 to "教師節",
        1010 to "國慶日", 1025 to "臺灣光復節", 1225 to "行憲紀念日",
    )
    // 農曆節日的國曆日期（月日）。不用 Android 內建的農曆：它把 2027 年春節算成 2/7，正確是 2/6
    private val lunarNames = listOf("春節", "元宵節", "端午節", "七夕", "中元節", "中秋節", "重陽節")
    private val lunar = mapOf(
        2026 to intArrayOf(217, 303, 619, 819, 827, 925, 1018),
        2027 to intArrayOf(206, 220, 609, 808, 816, 915, 1008),
        2028 to intArrayOf(126, 209, 528, 826, 903, 1003, 1026),
        2029 to intArrayOf(213, 227, 616, 816, 824, 922, 1016),
        2030 to intArrayOf(203, 217, 605, 805, 813, 912, 1005),
        2031 to intArrayOf(123, 206, 624, 824, 901, 1001, 1024),
        2032 to intArrayOf(211, 225, 612, 812, 820, 919, 1012),
        2033 to intArrayOf(131, 214, 601, 801, 809, 908, 1001),
        2034 to intArrayOf(219, 305, 620, 820, 828, 927, 1020),
        2035 to intArrayOf(208, 222, 610, 810, 818, 916, 1009),
        2036 to intArrayOf(128, 211, 530, 828, 905, 1004, 1027),
        2037 to intArrayOf(215, 301, 618, 817, 825, 924, 1017),
        2038 to intArrayOf(204, 218, 607, 807, 815, 913, 1007),
        2039 to intArrayOf(124, 207, 527, 826, 903, 1002, 1026),
        2040 to intArrayOf(212, 226, 614, 814, 822, 920, 1014),
        2041 to intArrayOf(201, 215, 603, 803, 811, 910, 1003),
        2042 to intArrayOf(122, 205, 622, 822, 830, 928, 1022),
        2043 to intArrayOf(210, 224, 611, 811, 819, 917, 1011),
        2044 to intArrayOf(130, 213, 531, 731, 808, 1005, 1029),
        2045 to intArrayOf(217, 303, 619, 819, 827, 925, 1018),
        2046 to intArrayOf(206, 220, 608, 808, 816, 915, 1008),
        2047 to intArrayOf(126, 209, 529, 827, 904, 1004, 1027),
        2048 to intArrayOf(214, 228, 615, 816, 824, 922, 1016),
        2049 to intArrayOf(202, 216, 604, 805, 813, 911, 1005),
        2050 to intArrayOf(123, 206, 623, 823, 831, 930, 1024),
    )

    fun nameOf(day: Calendar): String? {
        val md = (day.get(Calendar.MONTH) + 1) * 100 + day.get(Calendar.DAY_OF_MONTH)
        val y = day.get(Calendar.YEAR) % 100
        val qingming = 400 + (y * 0.2422 + 4.81).toInt() - y / 4   // valid 2000–2099
        lunarName(day)?.let { return it }
        if (md == qingming) return if (md == 404) "兒童節・清明節" else "清明節"
        return solar[md]
    }

    private fun lunarName(day: Calendar): String? {
        fun find(c: Calendar): String? {
            val md = (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
            return lunar[c.get(Calendar.YEAR)]?.indexOf(md)?.takeIf { it >= 0 }?.let { lunarNames[it] }
        }
        val tomorrow = (day.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        return find(day) ?: if (find(tomorrow) == "春節") "除夕" else null
    }

    fun next(now: Calendar): String {
        val c = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0) }
        for (i in 0..200) {
            val n = nameOf(c)
            if (n != null) return (if (i == 0) "今天" else "${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.DAY_OF_MONTH)}") + " " + n
            c.add(Calendar.DAY_OF_MONTH, 1)
        }
        return ""
    }
}
