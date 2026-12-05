package tm.tertip.tertip

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Refreshes every Tertip widget on the home screen. */
object Widgets {
    fun updateEverything(ctx: Context) {
        TertipWidgetProvider.updateAll(ctx)
        ProgressWidgetProvider.updateAll(ctx)
        SingleHabitWidgetProvider.updateAll(ctx)
    }

    fun dark(ctx: Context): Boolean =
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun ids(ctx: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cls))

    fun ring(ctx: Context, sizeDp: Int, progress: Float, color: Int, track: Int, strokeDp: Float = 9f): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val s = (sizeDp * d).toInt().coerceAtLeast(10)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeDp * d
            strokeCap = Paint.Cap.ROUND
        }
        val h = p.strokeWidth / 2
        val r = RectF(h, h, s - h, s - h)
        p.color = track
        c.drawArc(r, 0f, 360f, false, p)
        if (progress > 0f) {
            p.color = color
            c.drawArc(r, -90f, 360f * progress.coerceAtMost(1f), false, p)
        }
        return bmp
    }

    fun openApp(ctx: Context): PendingIntent? = WidgetRenderer.openAppIntent(ctx)

    fun onColor(c: Int): Int {
        val l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255
        return if (l > 0.62) 0xFF0B0F14.toInt() else Color.WHITE
    }
}

// --------------------------------------------------------------- 2x2 ring
class ProgressWidgetProvider : AppWidgetProvider() {
    companion object {
        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in Widgets.ids(ctx, ProgressWidgetProvider::class.java)) {
                try {
                    mgr.updateAppWidget(id, render(ctx))
                } catch (e: Exception) {
                    android.util.Log.e("TertipWidget", "ring failed", e)
                }
            }
        }

        fun render(ctx: Context): RemoteViews {
            val m = WidgetModel.load(ctx)
            val dark = Widgets.dark(ctx)
            val accent = m?.accent ?: 0xFFFF8652.toInt()
            val rv = RemoteViews(ctx.packageName, R.layout.tw_ring_widget)
            rv.setInt(R.id.bg, "setColorFilter", if (dark) 0xFF0D1218.toInt() else Color.WHITE)
            val today = WidgetModel.dateKey()
            val items = m?.idsFor(today)?.mapNotNull { m.habit(it) } ?: emptyList()
            val done = items.count { m!!.isDone(it, m.value(it, today)) }
            val total = items.size
            val progress = if (total == 0) 0f else done.toFloat() / total
            rv.setImageViewBitmap(
                R.id.ring,
                Widgets.ring(ctx, 120, progress, accent, (accent and 0x00FFFFFF) or 0x2E000000, 10f),
            )
            rv.setTextViewText(R.id.pct, if (total == 0) "—" else "${(progress * 100).toInt()}%")
            rv.setTextColor(R.id.pct, if (dark) Color.WHITE else 0xFF121722.toInt())
            rv.setTextViewText(R.id.count, if (total == 0) (m?.str("empty", "—") ?: "—") else "$done/$total")
            rv.setTextColor(R.id.count, if (dark) 0xFF8B94A3.toInt() else 0xFF687385.toInt())
            rv.setTextViewText(R.id.label, if (progress >= 1f && total > 0) "🔥 ${m?.streak ?: 0}" else (m?.str("today", "Today") ?: "Today"))
            rv.setTextColor(R.id.label, accent)
            Widgets.openApp(ctx)?.let { rv.setOnClickPendingIntent(R.id.root, it) }
            return rv
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, render(ctx))
    }
}

// ------------------------------------------------------ single habit button
class SingleHabitWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION = "tm.tertip.tertip.SINGLE_TAP"
        private const val PREFS = "tertip_single_widget"

        fun habitFor(ctx: Context, id: Int): String? =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("w_$id", null)

        fun setHabit(ctx: Context, id: Int, habitId: String) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("w_$id", habitId).apply()
        }

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            for (id in Widgets.ids(ctx, SingleHabitWidgetProvider::class.java)) update(ctx, mgr, id)
        }

        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            try {
                mgr.updateAppWidget(id, render(ctx, id))
            } catch (e: Exception) {
                android.util.Log.e("TertipWidget", "single failed", e)
            }
        }

        private fun clock(sec: Int): String {
            val h = sec / 3600
            val m = (sec % 3600) / 60
            val s = sec % 60
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
        }

        fun render(ctx: Context, id: Int): RemoteViews {
            val m = WidgetModel.load(ctx)
            val dark = Widgets.dark(ctx)
            val rv = RemoteViews(ctx.packageName, R.layout.tw_single_widget)
            rv.setInt(R.id.bg, "setColorFilter", if (dark) 0xFF0D1218.toInt() else Color.WHITE)
            val hid = habitFor(ctx, id)
            val h = if (m != null && hid != null) m.habit(hid) else null
            val text = if (dark) Color.WHITE else 0xFF121722.toInt()
            val sub = if (dark) 0xFF8B94A3.toInt() else 0xFF687385.toInt()
            rv.setTextColor(R.id.name, text)
            rv.setTextColor(R.id.value, sub)
            if (h == null) {
                rv.setTextViewText(R.id.name, "Tertip")
                rv.setTextViewText(R.id.value, "⚙")
                rv.setTextViewText(R.id.emoji, "+")
                rv.setImageViewBitmap(R.id.ring, Widgets.ring(ctx, 96, 0f, sub, (sub and 0x00FFFFFF) or 0x33000000, 7f))
                rv.setViewVisibility(R.id.chrono, View.GONE)
                val cfg = Intent(ctx, SingleHabitConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .setData(Uri.parse("tertip://single-config/$id"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                rv.setOnClickPendingIntent(
                    R.id.root,
                    PendingIntent.getActivity(ctx, 8000 + id, cfg, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
                return rv
            }
            val today = WidgetModel.dateKey()
            val v = m!!.value(h, today)
            val done = m.isDone(h, v)
            val running = m.isRunning(h.id, today)
            val c = h.color
            val progress = when {
                h.quit -> if (v > 0) 0f else 1f
                else -> (v.toFloat() / h.target).coerceIn(0f, 1f)
            }
            rv.setImageViewBitmap(R.id.ring, Widgets.ring(ctx, 96, progress, c, (c and 0x00FFFFFF) or 0x33000000, 7f))
            rv.setInt(R.id.dot, "setColorFilter", if (done && !h.quit) c else ((c and 0x00FFFFFF) or 0x40000000))
            rv.setTextViewText(R.id.emoji, if (done && !h.quit) "✓" else if (h.emoji.isNotEmpty()) h.emoji else h.initial)
            rv.setTextColor(R.id.emoji, if (done && !h.quit) Widgets.onColor(c) else text)
            rv.setTextViewText(R.id.name, h.name)
            val value = when {
                h.quit -> if (v > 0) m.str("slipped", "Slipped") else "${m.str("clean", "Clean")} · 🔥 ${h.streak}"
                h.track == "amount" -> "$v/${h.target} ${h.unit}"
                h.track == "time" -> "${clock(v)} / ${clock(h.target)}"
                done -> "✓ ${m.str("completed", "Completed")}"
                else -> if (h.streak > 0) "🔥 ${h.streak}" else m.str("todo", "Tap to complete")
            }
            rv.setTextViewText(R.id.value, value)
            if (running) {
                rv.setViewVisibility(R.id.value, View.GONE)
                rv.setViewVisibility(R.id.chrono, View.VISIBLE)
                rv.setTextColor(R.id.chrono, c)
                rv.setChronometer(R.id.chrono, SystemClock.elapsedRealtime() - v * 1000L, "%s / ${clock(h.target)}", true)
            } else {
                rv.setViewVisibility(R.id.value, View.VISIBLE)
                rv.setViewVisibility(R.id.chrono, View.GONE)
                rv.setChronometer(R.id.chrono, SystemClock.elapsedRealtime(), null, false)
            }
            val tap = Intent(ctx, SingleHabitWidgetProvider::class.java)
                .setAction(ACTION)
                .setData(Uri.parse("tertip://single/$id/${Uri.encode(h.id)}"))
                .putExtra(TertipWidgetProvider.EXTRA_HABIT, h.id)
            rv.setOnClickPendingIntent(
                R.id.root,
                PendingIntent.getBroadcast(ctx, 6000 + id, tap, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
            return rv
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) update(ctx, mgr, id)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == ACTION) {
            intent.getStringExtra(TertipWidgetProvider.EXTRA_HABIT)?.let { TertipWidgetProvider.handleTap(ctx, it) }
            Widgets.updateEverything(ctx)
            return
        }
        super.onReceive(ctx, intent)
    }
}

/** Lets the user choose which habit the big button controls. */
class SingleHabitConfigActivity : Activity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val m = WidgetModel.load(this)
        val lang = m?.lang ?: Locale.getDefault().language
        val dark = Widgets.dark(this)
        val bg = if (dark) 0xFF05080C.toInt() else 0xFFF3F5F9.toInt()
        val card = if (dark) 0xFF0D1218.toInt() else Color.WHITE
        val text = if (dark) 0xFFE9ECF2.toInt() else 0xFF121722.toInt()
        val muted = if (dark) 0xFF8B94A3.toInt() else 0xFF687385.toInt()
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val scroll = ScrollView(this).apply { setBackgroundColor(bg); fitsSystemWindows = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(24))
        }
        scroll.addView(col)
        setContentView(scroll)
        col.addView(TextView(this).apply {
            this.text = WidgetI18n.t(lang, "pickHabit")
            textSize = 24f
            setTextColor(text)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(4), 0, 0, dp(16))
        })
        val ids = mutableListOf<String>()
        try {
            val days = org.json.JSONObject(WidgetModel.prefs(this).getString(WidgetModel.JSON_KEY, "{}") ?: "{}").optJSONObject("habits")
            days?.keys()?.forEach { ids.add(it) }
        } catch (_: Exception) {
        }
        if (m == null || ids.isEmpty()) {
            col.addView(TextView(this).apply {
                this.text = m?.str("sync", "Open Tertip once to sync") ?: "Open Tertip once to sync"
                setTextColor(muted)
                textSize = 16f
            })
            return
        }
        for (hid in ids) {
            val h = m.habit(hid) ?: continue
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply { setColor(card); cornerRadius = dp(22).toFloat() }
                setPadding(dp(12), dp(12), dp(16), dp(12))
                setOnClickListener {
                    SingleHabitWidgetProvider.setHabit(this@SingleHabitConfigActivity, widgetId, h.id)
                    SingleHabitWidgetProvider.update(this@SingleHabitConfigActivity, AppWidgetManager.getInstance(this@SingleHabitConfigActivity), widgetId)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                    finish()
                }
            }
            row.addView(TextView(this).apply {
                this.text = if (h.emoji.isNotEmpty()) h.emoji else h.initial
                gravity = Gravity.CENTER
                textSize = 20f
                setTextColor(Widgets.onColor(h.color))
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(h.color) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
            row.addView(TextView(this).apply {
                this.text = h.name
                textSize = 17f
                setTextColor(text)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(14), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            })
        }
    }
}
