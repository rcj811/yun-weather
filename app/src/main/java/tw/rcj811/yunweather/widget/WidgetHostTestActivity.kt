package tw.rcj811.yunweather.widget

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import tw.rcj811.yunweather.data.AppSettings

/**
 * 測試用：像桌面一樣真的把小工具放進來（AppWidgetHost），用各種尺寸跑一次真實的更新流程。
 * 只有在測試時用 `adb shell appwidget grantbind` 給了權限才放得進來；一般手機上不會用到。
 */
class WidgetHostTestActivity : Activity() {
    private lateinit var host: AppWidgetHost
    private val ids = mutableListOf<Int>()
    private var oldPanel = 0
    private val placed = mutableListOf<Pair<String, android.view.View>>()
    private var oldScale = 1f

    private val classes = listOf(SmallWidget::class.java, ClockWidget::class.java, HourlyWidget::class.java, LargeWidget::class.java, ClearWidget::class.java, ClearDarkWidget::class.java)
    private val names = listOf("小方塊", "時鐘", "逐時", "大張", "透明時鐘", "透明時鐘黑字")

    // (kind, widthDp, heightDp): phones, resized, narrow and tablet sizes
    private val specs = listOf(
        Triple(5, 330, 190), Triple(5, 360, 160), Triple(5, 200, 130), Triple(5, 620, 260),
        Triple(4, 330, 190), Triple(4, 360, 160), Triple(4, 280, 150), Triple(4, 200, 130), Triple(4, 340, 260), Triple(4, 620, 260), Triple(4, 180, 220),
        Triple(0, 150, 150), Triple(0, 110, 110), Triple(0, 330, 150), Triple(0, 180, 230),
        Triple(1, 330, 160), Triple(1, 380, 200), Triple(1, 260, 150), Triple(1, 200, 110), Triple(1, 620, 260), Triple(1, 360, 120), Triple(1, 328, 171), Triple(1, 180, 200), Triple(1, 250, 240),
        Triple(2, 330, 80), Triple(2, 400, 110), Triple(2, 200, 60), Triple(2, 620, 120),
        Triple(3, 330, 330), Triple(3, 300, 460), Triple(3, 200, 200), Triple(3, 620, 480),
    )

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WidgetRenderer.checking = true
        WidgetRenderer.problems.clear()
        WidgetUpdater.stress = intent.getBooleanExtra("stress", false)
        val settings = AppSettings(this)
        oldScale = settings.widgetScale
        oldPanel = settings.clearPanel(false)
        settings.setClearPanel(false, if (WidgetUpdater.stress) 65 else 0)
        settings.widgetScale = intent.getFloatExtra("wscale", 0f).takeIf { it > 0f } ?: 1f

        host = AppWidgetHost(this, 7071)
        host.startListening()
        val mgr = AppWidgetManager.getInstance(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10f), dp(30f), dp(10f), dp(40f)) }
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(46, 74, 62)); addView(col) }
        setContentView(scroll)

        val avail = resources.displayMetrics.widthPixels / resources.displayMetrics.density - 20f
        for ((kind, w, h) in specs) {
            val id = host.allocateAppWidgetId()
            val opts = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
            }
            val ok = mgr.bindAppWidgetIdIfAllowed(id, ComponentName(this, classes[kind]), opts)
            val s = minOf(1f, avail / w)
            col.addView(TextView(this).apply {
                text = "${names[kind]}  ${w}×${h}dp" + (if (s < 1f) "（縮小 ${(s * 100).toInt()}% 顯示）" else "") + (if (ok) "" else "  ⚠ 無法放入")
                setTextColor(Color.WHITE); textSize = 12f; setPadding(0, dp(12f), 0, dp(4f))
            })
            if (!ok) WidgetRenderer.problems.add("cannot bind ${names[kind]}")
            if (!ok) { host.deleteAppWidgetId(id); continue }
            ids += id
            val view = host.createView(this, id, mgr.getAppWidgetInfo(id))
            placed += "${names[kind]} ${w}x${h}" to view
            val box = FrameLayout(this)
            if (kind >= 4) box.setBackgroundResource(if (ids.size % 2 == 0) tw.rcj811.yunweather.R.drawable.scene_fog else tw.rcj811.yunweather.R.drawable.scene_clear_day)   // stand-in wallpapers
            box.addView(view, FrameLayout.LayoutParams(dp(w.toFloat()), dp(h.toFloat())))
            view.pivotX = 0f; view.pivotY = 0f; view.scaleX = s; view.scaleY = s
            col.addView(box, LinearLayout.LayoutParams(dp(w * s), dp(h * s)))
        }
        WidgetUpdater.updateAll(this)
        scroll.postDelayed({ report() }, 9000)
    }

    /** check the views the "launcher" really shows, then write one line per problem to the log */
    private fun report() {
        // holiday table against known dates
        for ((ymd, want) in listOf(20261225 to "行憲紀念日", 20270205 to "除夕", 20270206 to "春節", 20270405 to "清明節", 20270609 to "端午節", 20270915 to "中秋節", 20280404 to "兒童節・清明節")) {
            val c = java.util.Calendar.getInstance().apply { set(ymd / 10000, ymd / 100 % 100 - 1, ymd % 100, 12, 0) }
            val got = Holidays.nameOf(c)
            if (got != want) WidgetRenderer.problems.add("holiday $ymd: $got, expected $want")
        }
        for ((name, v) in placed) {
            val overlay = v.findViewById<android.widget.ImageView>(tw.rcj811.yunweather.R.id.overlay)
            if (overlay?.drawable == null) WidgetRenderer.problems.add("$name: nothing drawn")
            clocks(v).forEach { c ->
                val l = c.layout
                if (l == null || l.lineCount != 1 || l.getEllipsisCount(0) > 0 || l.getLineWidth(0) > c.width + 1 || l.height > c.height + 1)
                    WidgetRenderer.problems.add("$name: clock '${c.text}' lines=${l?.lineCount} text=${l?.getLineWidth(0)}x${l?.height} box=${c.width}x${c.height}")
                android.util.Log.i("WIDGETCHECK", "clock $name '${c.text}' size=${c.textSize}")
            }
        }
        WidgetRenderer.problems.distinct().forEach { android.util.Log.e("WIDGETCHECK", "PROBLEM $it") }
        android.util.Log.i("WIDGETCHECK", "DONE widgets=${placed.size} problems=${WidgetRenderer.problems.distinct().size}")
    }

    private fun clocks(v: android.view.View): List<android.widget.TextClock> = when {
        v.visibility != android.view.View.VISIBLE -> emptyList()
        v is android.widget.TextClock -> listOf(v)
        v is android.view.ViewGroup -> (0 until v.childCount).flatMap { clocks(v.getChildAt(it)) }
        else -> emptyList()
    }

    override fun onDestroy() {
        host.stopListening()
        ids.forEach { host.deleteAppWidgetId(it) }
        WidgetUpdater.stress = false
        WidgetRenderer.checking = false
        AppSettings(this).widgetScale = oldScale
        AppSettings(this).setClearPanel(false, oldPanel)
        WidgetUpdater.updateAll(this)
        super.onDestroy()
    }
}
