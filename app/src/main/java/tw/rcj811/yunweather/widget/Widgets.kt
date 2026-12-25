package tw.rcj811.yunweather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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

/** 透明時鐘：鬧鐘一改就跟著更新 */
open class ClearWidget : BaseWidget() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED) WidgetUpdater.updateKind(context, WidgetUpdater.kindOf(this))
        else super.onReceive(context, intent)
    }
}

/** 透明時鐘的黑字版，給淺色桌布用 */
class ClearDarkWidget : ClearWidget()

object WidgetUpdater {
    private val providers = listOf(SmallWidget::class.java, ClockWidget::class.java, HourlyWidget::class.java, LargeWidget::class.java, ClearWidget::class.java, ClearDarkWidget::class.java)
    const val FRAMES = 12
    private val panels = intArrayOf(
        R.drawable.w_panel_light_1, R.drawable.w_panel_light_2, R.drawable.w_panel_light_3,
        R.drawable.w_panel_dark_1, R.drawable.w_panel_dark_2, R.drawable.w_panel_dark_3,
    )

    /** 測試用：顯示極端資料（長地名、負溫、100% 降雨） */
    @Volatile var stress = false

    fun kindOf(p: BaseWidget) = when (p) {
        is ClockWidget -> 1
        is HourlyWidget -> 2
        is LargeWidget -> 3
        is ClearDarkWidget -> 5      // before ClearWidget: it is a subclass
        is ClearWidget -> 4
        else -> 0
    }

    fun updateAll(ctx: Context) {
        for (kind in providers.indices) updateKind(ctx, kind)
    }

    fun updateKind(ctx: Context, kind: Int) {
        val mgr = AppWidgetManager.getInstance(ctx)
        for (id in mgr.getAppWidgetIds(ComponentName(ctx, providers[kind]))) updateOne(ctx, mgr, id, kind)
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
            feels = WeatherInfo.deg(w.current.feels),
            icon = WeatherInfo.iconNow(w),
            hours = w.hourly.take(6).mapIndexed { i, h ->
                WHour(if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), WeatherInfo.icon(h.code, h.isDay), WeatherInfo.deg(h.temp))
            },
            days = w.daily.take(5).mapIndexed { i, dd ->
                WDay(WeatherInfo.dayLabel(i, dd.date, w.utcOffset), WeatherInfo.icon(dd.code, true), WeatherInfo.deg(dd.tMin), WeatherInfo.deg(dd.tMax), dd.pop)
            },
        )
    }

    /** kind: 0=小方塊 1=時鐘 2=逐時 3=大張 4=透明時鐘白字 5=透明時鐘黑字；widthDp/heightDp 為小工具實際大小（0 = 未知，用預設） */
    fun buildFor(ctx: Context, kind: Int, widthDp: Float = 0f, heightDp: Float = 0f): RemoteViews {
        val rv = RemoteViews(ctx.packageName, when (kind) { 4 -> R.layout.widget_clear; 5 -> R.layout.widget_clear_dark; else -> R.layout.widget_base })
        val (city, w) = Repository.primary(ctx)
        val user = AppSettings(ctx).widgetScale.coerceIn(0.6f, 1.8f)

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(R.id.root, open)

        if (kind == 4 || kind == 5) {   // no background, the clock is always visible
            val info = if (stress) ClearInfo.STRESS else ClearInfo.read(ctx)
            val black = kind == 5
            val panel = AppSettings(ctx).clearPanel(black)
            var iw = widthDp; var ih = heightDp
            if (panel > 0) {   // a translucent plate behind the text; everything moves in a little so it does not touch the edge
                if (iw <= 40f) iw = 330f
                if (ih <= 30f) ih = 190f
                val px = minOf(12f, iw * 0.04f); val py = minOf(10f, ih * 0.06f)
                val den = ctx.resources.displayMetrics.density
                rv.setInt(R.id.root, "setBackgroundResource", panels[(if (black) 0 else 3) + panel - 1])
                rv.setViewPadding(R.id.root, (px * den).toInt(), (py * den).toInt(), (px * den).toInt(), (py * den).toInt())
                iw -= 2 * px; ih -= 2 * py
            } else {           // launchers reuse the old view: clear what an earlier setting left behind
                rv.setInt(R.id.root, "setBackgroundResource", 0)
                rv.setViewPadding(R.id.root, 0, 0, 0, 0)
            }
            rv.setImageViewBitmap(R.id.overlay, WidgetRenderer.render(ctx, kind, iw, ih, dataFor(w, city.name), user, info).bitmap)
            return rv
        }

        // animated background frames
        val set = if (w != null) WeatherInfo.widgetSet(WeatherInfo.scene(w), w.current.code) else "partly"
        for (f in 0 until FRAMES) rv.setImageViewResource(frameIds[f], frameRes(set, f))

        val name = if (kind == 0 && city.name.contains(' ')) city.name.substringAfterLast(' ') else city.name
        val r = WidgetRenderer.render(ctx, kind, widthDp, heightDp, dataFor(w, name), user)
        rv.setImageViewBitmap(R.id.overlay, r.bitmap)

        rv.setViewVisibility(R.id.clockWide, if (r.clock == ClockMode.WIDE) View.VISIBLE else View.GONE)
        rv.setViewVisibility(R.id.clockTall, if (r.clock == ClockMode.TALL) View.VISIBLE else View.GONE)
        return rv
    }

    private val frameIds = intArrayOf(R.id.f0, R.id.f1, R.id.f2, R.id.f3, R.id.f4, R.id.f5, R.id.f6, R.id.f7, R.id.f8, R.id.f9, R.id.f10, R.id.f11)
    private fun frameRes(set: String, i: Int) = R.drawable::class.java.getField("wf_${set}_%02d".format(i)).getInt(null)
}
