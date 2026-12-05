package tm.tertip.tertip

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import org.json.JSONObject
import java.util.Calendar

/**
 * Interactive "Today" widget. Tapping a habit's circle completes it (or adds
 * one to an amount, or starts/stops a timer) without opening the app. The
 * change is shown instantly and queued for the app (see WidgetService).
 */
class TertipWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TAP = "tm.tertip.tertip.WIDGET_TAP"
        const val ACTION_REFRESH = "tm.tertip.tertip.WIDGET_REFRESH"
        const val EXTRA_HABIT = "habit"

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, TertipWidgetProvider::class.java))
            for (id in ids) update(ctx, mgr, id)
        }

        fun update(ctx: Context, mgr: AppWidgetManager, id: Int) {
            try {
                val cfg = WidgetConfig.load(ctx, id)
                mgr.updateAppWidget(id, WidgetRenderer.render(ctx, id, cfg, WidgetRenderer.sizeDp(ctx, mgr, id)))
            } catch (e: Exception) {
                android.util.Log.e("TertipWidget", "render failed", e)
            }
        }

        /** Refresh right after midnight so the list switches to the new day. */
        fun scheduleMidnight(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 30)
            }
            val i = Intent(ctx, TertipWidgetProvider::class.java).setAction(ACTION_REFRESH)
            val pi = PendingIntent.getBroadcast(ctx, 4242, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            try {
                am.set(AlarmManager.RTC, cal.timeInMillis, pi)
            } catch (_: Exception) {
            }
        }

        fun handleTap(ctx: Context, habitId: String) {
            val m = WidgetModel.load(ctx) ?: return
            val h = m.habit(habitId) ?: return
            val d = WidgetModel.dateKey()
            val now = System.currentTimeMillis()
            val action = JSONObject().put("id", h.id).put("d", d).put("ts", now)
            when {
                h.track == "time" && !h.quit -> {
                    if (m.runDate(h.id) != null) {
                        val stopped = m.stopRun(h.id, now)
                        if (stopped != null) {
                            val (rd, el) = stopped
                            m.setStored(h.id, rd, m.stored(h.id, rd) + el)
                        }
                        action.put("op", "stop")
                    } else {
                        m.unskip(h.id, d)
                        m.startRun(h.id, d, now)
                        action.put("op", "start")
                    }
                }
                h.track == "amount" && !h.quit -> {
                    val v = m.stored(h.id, d) + 1
                    m.setStored(h.id, d, v)
                    action.put("op", "set").put("v", v)
                }
                else -> {
                    val v = if (m.stored(h.id, d) > 0) 0 else 1
                    m.setStored(h.id, d, v)
                    action.put("op", "set").put("v", v)
                }
            }
            m.save(ctx)
            m.enqueue(ctx, action)
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) update(ctx, mgr, id)
        scheduleMidnight(ctx)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        update(ctx, mgr, id)
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        for (id in ids) WidgetConfig.delete(ctx, id)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAP -> {
                intent.getStringExtra(EXTRA_HABIT)?.let { handleTap(ctx, it) }
                Widgets.updateEverything(ctx)
            }
            ACTION_REFRESH, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED -> {
                Widgets.updateEverything(ctx)
                scheduleMidnight(ctx)
            }
            else -> super.onReceive(ctx, intent)
        }
    }
}
