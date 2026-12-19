package tw.rcj811.yunweather.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import tw.rcj811.yunweather.MainActivity
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.CityStore
import tw.rcj811.yunweather.data.Kind
import tw.rcj811.yunweather.data.Repository
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.widget.WidgetUpdater
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** 背景約每小時更新一次：抓天氣、更新小工具、需要時發通知 */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val cities = CityStore(ctx).all()
        val data = Repository.refreshAll(ctx, cities)
        WidgetUpdater.updateAll(ctx)
        val primary = cities.first()
        data[primary.id]?.let { notifyIfNeeded(ctx, primary.name, it) }
        return Result.success()
    }

    private fun notifyIfNeeded(ctx: Context, cityName: String, w: Weather) {
        val s = AppSettings(ctx)
        if (!s.notify) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val now = System.currentTimeMillis()
        val hour = WeatherInfo.cal(now / 1000, w.utcOffset).get(Calendar.HOUR_OF_DAY)
        val today = WeatherInfo.dateLabel(now / 1000, w.utcOffset)

        if (s.notifyMorning && hour in 6..9 && s.getString("morningDay") != today) {
            s.putString("morningDay", today)
            post(ctx, 1, "早安！$cityName 今天${WeatherInfo.text(w.today?.code ?: w.current.code)}", WeatherInfo.summary(w))
        }
        val rainingNow = WeatherInfo.kind(w.current.code) in listOf(Kind.DRIZZLE, Kind.RAIN, Kind.HEAVY_RAIN, Kind.THUNDER)
        val soon = w.hourly.drop(1).take(3).filter { it.pop >= 60 }
        if (s.notifyRain && !rainingNow && soon.isNotEmpty() && now - s.getLong("rainAt") > 6 * 3600_000L) {
            s.putLong("rainAt", now)
            val first = soon.first()
            post(
                ctx, 2, "☂ $cityName 快下雨了",
                "${WeatherInfo.hourLabel(first.time, w.utcOffset)}左右降雨機率 ${soon.maxOf { it.pop }}%，出門記得帶傘。",
            )
        }
        val air = w.air
        if (s.notifyAir && air != null && air.aqi > 100 && now - s.getLong("airAt") > 12 * 3600_000L) {
            s.putLong("airAt", now)
            val lv = WeatherInfo.aqiLevel(air.aqi)
            post(ctx, 3, "$cityName 空氣品質：${lv.name}（AQI ${air.aqi}）", "${lv.advice}。PM2.5 ${air.pm25.roundToInt()} μg/m³")
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(ctx: Context, id: Int, title: String, text: String) {
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_cloud)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (e: SecurityException) { }
    }

    companion object {
        const val CHANNEL = "weather"

        fun createChannel(ctx: Context) {
            val ch = NotificationChannel(CHANNEL, "天氣提醒", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "降雨、空氣品質與早安天氣"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("refreshNow", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
