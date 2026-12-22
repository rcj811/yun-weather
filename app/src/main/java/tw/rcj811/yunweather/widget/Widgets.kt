package tw.rcj811.yunweather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.widget.RemoteViews
import tw.rcj811.yunweather.MainActivity
import tw.rcj811.yunweather.R
import tw.rcj811.yunweather.data.AppSettings
import tw.rcj811.yunweather.data.Repository
import tw.rcj811.yunweather.data.WeatherInfo
import tw.rcj811.yunweather.work.RefreshWorker

open class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdater.updateAll(context)
        RefreshWorker.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) {
        WidgetUpdater.updateAll(context)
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

    /** 每種小工具的「標準大小」(dp)，實際大小超過時字跟著放大 */
    private val baseW = floatArrayOf(150f, 300f, 300f, 300f)
    private val baseH = floatArrayOf(150f, 150f, 75f, 340f)

    const val FRAMES = 12

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        providers.forEachIndexed { i, cls ->
            // launchers report the portrait size as (minWidth, maxHeight) and the landscape size as (maxWidth, minHeight);
            // give the launcher one layout for each orientation so it switches by itself when the tablet rotates
            for (id in mgr.getAppWidgetIds(ComponentName(ctx, cls))) {
                val o = mgr.getAppWidgetOptions(id)
                val lw = pick(o, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val lh = pick(o, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                val pw = pick(o, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
                val ph = pick(o, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                val views = RemoteViews(buildFor(ctx, i, lw, lh), buildFor(ctx, i, pw, ph))
                mgr.updateAppWidget(id, views)
            }
        }
    }

    private fun pick(o: Bundle, first: String, fallback: String): Float {
        val x = o.getInt(first, 0)
        return if (x > 0) x.toFloat() else o.getInt(fallback, 0).toFloat()
    }

    /** 每種小工具在倍率 1 時，內容（不含上下留白）大約需要的高度 dp，用來保證字不會被切掉 */
    private val contentH = floatArrayOf(112f, 92f, 64f, 0f)
    private val padV = floatArrayOf(28f, 32f, 8f, 32f)

    @Suppress("UNUSED_PARAMETER")
    private fun id(ctx: Context, name: String) = R.id::class.java.getField(name).getInt(null)
    @Suppress("UNUSED_PARAMETER")
    private fun drawable(ctx: Context, name: String) = R.drawable::class.java.getField(name).getInt(null)

    /** kind: 0=小方塊 1=時鐘 2=逐時 3=大張；widthDp/heightDp 為小工具實際大小（0 = 未知） */
    fun buildFor(ctx: Context, kind: Int, widthDp: Float = 0f, heightDp: Float = 0f): RemoteViews {
        val rv = RemoteViews(ctx.packageName, layouts[kind])
        val (city, w) = Repository.primary(ctx)
        val user = AppSettings(ctx).widgetScale
        val sizeK = if (widthDp > 0 && heightDp > 0) minOf(widthDp / baseW[kind], heightDp / baseH[kind]).coerceIn(0.75f, 2.4f) else 1f
        var k = sizeK * user
        if (heightDp > 0 && contentH[kind] > 0) k = minOf(k, ((heightDp - padV[kind]) / contentH[kind]).coerceAtLeast(0.6f))

        fun text(name: String, value: String?, sp: Float) {
            val vid = id(ctx, name)
            if (value != null) rv.setTextViewText(vid, value)
            rv.setTextViewTextSize(vid, TypedValue.COMPLEX_UNIT_SP, sp * k)
        }
        fun icon(name: String, res: Int?, dp: Float) {
            val vid = id(ctx, name)
            if (res != null) rv.setImageViewResource(vid, res)
            if (Build.VERSION.SDK_INT >= 31) {
                rv.setViewLayoutWidth(vid, dp * k, TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutHeight(vid, dp * k, TypedValue.COMPLEX_UNIT_DIP)
            }
        }

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        rv.setOnClickPendingIntent(R.id.root, open)

        val citySp = floatArrayOf(14f, 13f, 12f, 16f)[kind]
        val tempSp = floatArrayOf(46f, 36f, 32f, 50f)[kind]
        val condSp = floatArrayOf(13f, 14f, 0f, 14f)[kind]
        // the 2x2 tile is narrow: show only the district (e.g. 西區) so it is not cut off
        val shownCity = if (kind == 0 && city.name.contains(' ')) city.name.substringAfterLast(' ') else city.name
        text("city", shownCity, citySp)
        if (kind == 1) { text("clock", null, 56f); text("date", null, 15f) }

        if (w == null) {
            text("temp", "--°", tempSp)
            if (kind != 2) text("cond", "點我更新天氣", condSp)
            return rv
        }
        val scene = WeatherInfo.scene(w)
        val set = WeatherInfo.widgetSet(scene, w.current.code)
        for (f in 0 until FRAMES) {
            rv.setImageViewResource(id(ctx, "f$f"), drawable(ctx, "wf_${set}_%02d".format(f)))
        }
        text("temp", WeatherInfo.deg(w.current.temp), tempSp)
        val d = w.today
        val cond = WeatherInfo.conditionText(w) + (d?.let { " ↑${WeatherInfo.deg(it.tMax)} ↓${WeatherInfo.deg(it.tMin)}" } ?: "")
        if (kind != 2) {
            val pop = d?.pop ?: 0
            val popTxt = if (pop > 0) "  ☂${pop}%" else ""
            val condShown = if (kind == 0) WeatherInfo.conditionText(w) + popTxt + (d?.let { "\n↑${WeatherInfo.deg(it.tMax)} ↓${WeatherInfo.deg(it.tMin)}" } ?: "")
                else cond + popTxt
            text("cond", condShown, condSp)
            icon("icon", WeatherInfo.icon(w.current.code, w.current.isDay), floatArrayOf(40f, 44f, 0f, 60f)[kind])
        }

        val hourCount = when (kind) { 2 -> 5; 3 -> 6; else -> 0 }
        for (i in 0 until hourCount) {
            val h = w.hourly.getOrNull(i) ?: break
            text("h${i}_time", if (i == 0) "現在" else WeatherInfo.hourLabel(h.time, w.utcOffset), 12f)
            icon("h${i}_icon", WeatherInfo.icon(h.code, h.isDay), if (kind == 2) 28f else 26f)
            text("h${i}_temp", WeatherInfo.deg(h.temp), 14f)
        }
        if (kind == 3) {
            for (i in 0 until 5) {
                val dd = w.daily.getOrNull(i) ?: break
                text("d${i}_name", WeatherInfo.dayLabel(i, dd.date, w.utcOffset), 13f)
                icon("d${i}_icon", WeatherInfo.icon(dd.code, true), 22f)
                text("d${i}_pop", if (dd.pop >= 10) "☂ ${dd.pop}%" else "", 11f)
                text("d${i}_range", "${WeatherInfo.deg(dd.tMin)} / ${WeatherInfo.deg(dd.tMax)}", 13f)
            }
        }
        return rv
    }
}
