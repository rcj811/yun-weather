package tw.rcj811.yunweather.widget

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.util.ChineseCalendar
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

/** 台灣的國定假日與民俗節日；農曆節日由系統的農曆換算，不用每年更新 */
object Holidays {
    private val solar = mapOf(
        101 to "元旦", 228 to "和平紀念日", 404 to "兒童節", 501 to "勞動節", 928 to "教師節",
        1010 to "國慶日", 1025 to "臺灣光復節", 1225 to "行憲紀念日",
    )
    private val lunar = mapOf(101 to "春節", 115 to "元宵節", 505 to "端午節", 707 to "七夕", 715 to "中元節", 815 to "中秋節", 909 to "重陽節")

    fun nameOf(day: Calendar): String? {
        val md = (day.get(Calendar.MONTH) + 1) * 100 + day.get(Calendar.DAY_OF_MONTH)
        val y = day.get(Calendar.YEAR) % 100
        val qingming = 400 + (y * 0.2422 + 4.81).toInt() - y / 4   // valid 2000–2099
        lunarName(day)?.let { return it }
        if (md == qingming) return if (md == 404) "兒童節・清明節" else "清明節"
        return solar[md]
    }

    private fun lunarName(day: Calendar): String? {
        fun md(offset: Int): Int {
            val c = ChineseCalendar(java.util.Date(day.timeInMillis + offset * 86_400_000L))
            if (c.get(ChineseCalendar.IS_LEAP_MONTH) == 1) return 0
            return (c.get(android.icu.util.Calendar.MONTH) + 1) * 100 + c.get(android.icu.util.Calendar.DAY_OF_MONTH)
        }
        return lunar[md(0)] ?: if (md(1) == 101) "除夕" else null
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
