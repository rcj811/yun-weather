package tw.rcj811.yunweather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import tw.rcj811.yunweather.MainActivity
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.Repository
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.work.RefreshWorker

open class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.updateAll(context)
        RefreshWorker.schedule(context)
    }

    override fun onEnabled(context: Context) {
        RefreshWorker.schedule(context)
        RefreshWorker.runNow(context)
    }
}

class SmallWidget : BaseWidget()
class ClockWidget : BaseWidget()
class HourlyWidget : BaseWidget()
class LargeWidget : BaseWidget()

object WidgetUpdater {
    private val providers = listOf(SmallWidget::class.java, ClockWidget::class.java, HourlyWidget::class.java, LargeWidget::class.java)
    private val layouts = intArrayOf(R.layout.widget_small, R.layout.widget_clock, R.layout.widget_hourly, R.layout.widget_large)

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        providers.forEachIndexed { i, cls ->
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, buildFor(ctx, i))
        }
    }

    private fun id(ctx: Context, name: String) = ctx.resources.getIdentifier(name, "id", ctx.packageName)

    /** kind: 0=小方塊 1=時鐘 2=逐時 3=大張 */
    fun buildFor(ctx: Context, kind: Int): RemoteViews {
        val rv = RemoteViews(ctx.packageName, layouts[kind])
        val (city, w) = Repository.primary(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(R.id.root, open)
        rv.setTextViewText(R.id.city, city.name)
        if (w == null) {
            rv.setTextViewText(R.id.temp, "--°")
            rv.setTextViewText(R.id.cond, "點我更新天氣")
            return rv
        }
        val scene = WeatherInfo.scene(w)
        rv.setImageViewResource(R.id.bg, scene.widget)
        if (kind != 2) rv.setImageViewResource(R.id.icon, WeatherInfo.icon(w.current.code, w.current.isDay))
        rv.setTextViewText(R.id.temp, WeatherInfo.deg(w.current.temp))
        val d = w.today
        val cond = WeatherInfo.text(w.current.code) + (d?.let { " ↑${WeatherInfo.deg(it.tMax)} ↓${WeatherInfo.deg(it.tMin)}" } ?: "")
        if (kind != 2) rv.setTextViewText(R.id.cond, cond)

        val hourCount = when (kind) { 2 -> 5; 3 -> 6; else -> 0 }
        for (i in 0 until hourCount) {
            val h = w.hourly.getOrNull(i) ?: break
            rv.setTextViewText(id(ctx, "h${i}_time"), if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset))
            rv.setImageViewResource(id(ctx, "h${i}_icon"), WeatherInfo.icon(h.code, h.isDay))
            rv.setTextViewText(id(ctx, "h${i}_temp"), WeatherInfo.deg(h.temp))
        }
        if (kind == 3) {
            for (i in 0 until 5) {
                val dd = w.daily.getOrNull(i) ?: break
                rv.setTextViewText(id(ctx, "d${i}_name"), WeatherInfo.dayLabel(i, dd.date, w.utcOffset))
                rv.setImageViewResource(id(ctx, "d${i}_icon"), WeatherInfo.icon(dd.code, true))
                rv.setTextViewText(id(ctx, "d${i}_pop"), if (dd.pop >= 10) "☂ ${dd.pop}%" else "")
                rv.setTextViewText(id(ctx, "d${i}_range"), "${WeatherInfo.deg(dd.tMin)} / ${WeatherInfo.deg(dd.tMax)}")
            }
        }
        return rv
    }
}
