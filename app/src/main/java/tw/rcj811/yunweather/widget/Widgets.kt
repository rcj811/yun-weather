package tw.rcj811.yunweather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import tw.rcj811.yunweather.MainActivity
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.Repository
import tw.rcj811.yunweather.data.Weather
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.work.RefreshWorker

open class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.updateAll(context)
        RefreshWorker.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        WidgetUpdater.updateOne(context, manager, id, WidgetUpdater.kindOf(this))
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
    const val FRAMES = 12

    /** 測試用：顯示極端資料（長地名、負溫、100% 降雨） */
    @Volatile var stress = false

    fun kindOf(p: BaseWidget) = when (p) {
        is ClockWidget -> 1
        is HourlyWidget -> 2
        is LargeWidget -> 3
        else -> 0
    }

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        providers.forEachIndexed { kind, cls ->
            for (id in mgr.getAppWidgetIds(ComponentName(ctx, cls))) updateOne(ctx, mgr, id, kind)
        }
    }

    /**
     * Launchers report the portrait size as (minWidth, maxHeight) and the landscape size as (maxWidth, minHeight).
     * We draw one picture for each orientation and let the launcher pick, so a rotating tablet never shows a stretched one.
     */
    fun updateOne(ctx: Context, mgr: AppWidgetManager, id: Int, kind: Int) {
        val o = mgr.getAppWidgetOptions(id)
        val minW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).toFloat()
        val maxW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).toFloat()
        val minH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0).toFloat()
        val maxH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).toFloat()
        val portW = if (minW > 0) minW else maxW
        val portH = if (maxH > 0) maxH else minH
        val landW = if (maxW > 0) maxW else minW
        val landH = if (minH > 0) minH else maxH
        val views = if (portW == landW && portH == landH) buildFor(ctx, kind, portW, portH)
        else RemoteViews(buildFor(ctx, kind, landW, landH), buildFor(ctx, kind, portW, portH))
        mgr.updateAppWidget(id, views)
    }

    fun dataFor(w: Weather?, cityName: String): WData? {
        if (stress) return WidgetRenderer.stressData(R.drawable.ic_w_thunder, R.drawable.ic_w_rain)
        if (w == null) return null
        val d = w.today
        return WData(
            city = cityName,
            temp = WeatherInfo.deg(w.current.temp),
            cond = WeatherInfo.conditionText(w),
            hi = d?.let { WeatherInfo.deg(it.tMax) } ?: "--",
            lo = d?.let { WeatherInfo.deg(it.tMin) } ?: "--",
            pop = d?.pop ?: 0,
            icon = WeatherInfo.icon(w.current.code, w.current.isDay),
            hours = w.hourly.take(6).mapIndexed { i, h ->
                WHour(if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), WeatherInfo.icon(h.code, h.isDay), WeatherInfo.deg(h.temp))
            },
            days = w.daily.take(5).mapIndexed { i, dd ->
                WDay(WeatherInfo.dayLabel(i, dd.date, w.utcOffset), WeatherInfo.icon(dd.code, true), WeatherInfo.deg(dd.tMin), WeatherInfo.deg(dd.tMax), dd.pop)
            },
        )
    }

    /** kind: 0=小方塊 1=時鐘 2=逐時 3=大張；widthDp/heightDp 為小工具實際大小（0 = 未知，用預設） */
    fun buildFor(ctx: Context, kind: Int, widthDp: Float = 0f, heightDp: Float = 0f): RemoteViews {
        val rv = RemoteViews(ctx.packageName, R.layout.widget_base)
        val (city, w) = Repository.primary(ctx)
        val user = AppSettings(ctx).widgetScale
        // the user's font-size choice: lay out as if the widget were smaller/larger; the picture is stretched to the real size
        val wDp = if (widthDp > 0) widthDp / user else 0f
        val hDp = if (heightDp > 0) heightDp / user else 0f

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(R.id.root, open)

        // animated background frames
        val set = if (w != null) WeatherInfo.widgetSet(WeatherInfo.scene(w), w.current.code) else "partly"
        for (f in 0 until FRAMES) rv.setImageViewResource(frameIds[f], frameRes(set, f))

        val name = if (kind == 0 && city.name.contains(' ')) city.name.substringAfterLast(' ') else city.name
        val r = WidgetRenderer.render(ctx, kind, wDp, hDp, dataFor(w, name))
        rv.setImageViewBitmap(R.id.overlay, r.bitmap)

        val c = r.clock
        if (c.visible) {
            rv.setViewVisibility(R.id.clockBox, View.VISIBLE)
            // the picture was laid out at 1/user scale: give the clock the same visual scale
            rv.setViewPadding(R.id.clockBox, (c.padLeftPx * user).toInt(), (c.padTopPx * user).toInt(), 0, 0)
            rv.setTextViewTextSize(R.id.clock, TypedValue.COMPLEX_UNIT_PX, c.clockPx * user)
            rv.setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_PX, c.datePx * user)
        } else {
            rv.setViewVisibility(R.id.clockBox, View.GONE)
        }
        return rv
    }

    private val frameIds = intArrayOf(R.id.f0, R.id.f1, R.id.f2, R.id.f3, R.id.f4, R.id.f5, R.id.f6, R.id.f7, R.id.f8, R.id.f9, R.id.f10, R.id.f11)
    private fun frameRes(set: String, i: Int) = R.drawable::class.java.getField("wf_${set}_%02d".format(i)).getInt(null)
}
