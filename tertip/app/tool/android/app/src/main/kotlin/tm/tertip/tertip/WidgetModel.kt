package tm.tertip.tertip

import android.content.Context
import android.content.SharedPreferences
import es.antonborri.home_widget.HomeWidgetPlugin
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WidgetHabit(
    val id: String,
    val name: String,
    val color: Int,
    val emoji: String,
    val initial: String,
    val quit: Boolean,
    val track: String,
    val target: Int,
    val unit: String,
    val streak: Int,
)

/** Snapshot written by the Flutter app (see WidgetService.snapshot). */
class WidgetModel(private val root: JSONObject) {

    companion object {
        const val JSON_KEY = "tertip_widget_json"
        const val QUEUE_KEY = "tertip_widget_queue"

        fun prefs(ctx: Context): SharedPreferences = HomeWidgetPlugin.getData(ctx)

        fun load(ctx: Context): WidgetModel? {
            val raw = prefs(ctx).getString(JSON_KEY, null) ?: return null
            return try {
                WidgetModel(JSONObject(raw))
            } catch (e: Exception) {
                null
            }
        }

        fun dateKey(d: Date = Date()): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d)
    }

    val lang: String get() = root.optString("lang", Locale.getDefault().language)
    val streak: Int get() = root.optInt("streak", 0)
    val accent: Int get() = root.optLong("accent", 0xFFFF8652).toInt()

    fun str(key: String, def: String): String = root.optJSONObject("str")?.optString(key, def) ?: def

    fun habit(id: String): WidgetHabit? {
        val o = root.optJSONObject("habits")?.optJSONObject(id) ?: return null
        return WidgetHabit(
            id = id,
            name = o.optString("n"),
            color = o.optLong("c", 0xFF2196F3).toInt(),
            emoji = o.optString("e"),
            initial = o.optString("i", "?"),
            quit = o.optBoolean("q"),
            track = o.optString("t", "task"),
            target = maxOf(1, o.optInt("g", 1)),
            unit = o.optString("u"),
            streak = o.optInt("st", 0),
        )
    }

    fun idsFor(date: String): List<String>? {
        val arr = root.optJSONObject("days")?.optJSONArray(date) ?: return null
        return (0 until arr.length()).map { arr.getString(it) }
    }

    fun stored(id: String, date: String): Int =
        root.optJSONObject("values")?.optInt("$id|$date", 0) ?: 0

    fun runDate(id: String): String? = root.optJSONObject("runs")?.optJSONObject(id)?.optString("d")

    fun runStart(id: String): Long = root.optJSONObject("runs")?.optJSONObject(id)?.optLong("s", 0L) ?: 0L

    fun isRunning(id: String, date: String): Boolean = runDate(id) == date

    /** Value including a running timer. */
    fun value(h: WidgetHabit, date: String): Int {
        var v = stored(h.id, date)
        if (isRunning(h.id, date)) {
            v += ((System.currentTimeMillis() - runStart(h.id)) / 1000).toInt().coerceAtLeast(0)
        }
        return v
    }

    fun isSkipped(id: String, date: String): Boolean {
        val arr = root.optJSONArray("skips") ?: return false
        for (i in 0 until arr.length()) if (arr.optString(i) == "$id|$date") return true
        return false
    }

    fun isDone(h: WidgetHabit, v: Int): Boolean = if (h.quit) v <= 0 else v >= h.target

    fun weekdayShort(cal: Calendar): String {
        val iso = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1
        val names = root.optJSONArray("wd")
        val order = root.optJSONArray("wdOrder")
        if (names != null && order != null) {
            for (i in 0 until order.length()) if (order.optInt(i) == iso) return names.optString(i)
        }
        return SimpleDateFormat("EEE", Locale.getDefault()).format(cal.time)
    }

    fun monthShort(m: Int): String =
        root.optJSONArray("months")?.optString(m - 1)
            ?: SimpleDateFormat("MMM", Locale.getDefault()).format(Calendar.getInstance().apply { set(Calendar.MONTH, m - 1) }.time)

    // ------------------------------------------------------------ mutations
    private fun obj(name: String): JSONObject {
        val o = root.optJSONObject(name)
        if (o != null) return o
        val n = JSONObject()
        root.put(name, n)
        return n
    }

    fun setStored(id: String, date: String, v: Int) {
        val values = obj("values")
        if (v <= 0) values.remove("$id|$date") else values.put("$id|$date", v)
        unskip(id, date)
    }

    fun unskip(id: String, date: String) {
        val arr = root.optJSONArray("skips") ?: return
        val out = JSONArray()
        for (i in 0 until arr.length()) if (arr.optString(i) != "$id|$date") out.put(arr.optString(i))
        root.put("skips", out)
    }

    fun startRun(id: String, date: String, ts: Long) {
        obj("runs").put(id, JSONObject().put("d", date).put("s", ts))
    }

    /** Stops the timer and returns (date, elapsedSeconds). */
    fun stopRun(id: String, ts: Long): Pair<String, Int>? {
        val runs = root.optJSONObject("runs") ?: return null
        val r = runs.optJSONObject(id) ?: return null
        runs.remove(id)
        val elapsed = ((ts - r.optLong("s", ts)) / 1000).toInt().coerceAtLeast(0)
        return Pair(r.optString("d"), elapsed)
    }

    fun save(ctx: Context) {
        prefs(ctx).edit().putString(JSON_KEY, root.toString()).commit()
    }

    /** Appends an action for the app to apply; prunes already applied ones. */
    fun enqueue(ctx: Context, action: JSONObject) {
        val p = prefs(ctx)
        val applied = root.optInt("applied", 0)
        val old = try {
            JSONArray(p.getString(QUEUE_KEY, "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val kept = JSONArray()
        var maxSeq = applied
        for (i in 0 until old.length()) {
            val a = old.optJSONObject(i) ?: continue
            val seq = a.optInt("seq", 0)
            if (seq > applied) {
                kept.put(a)
                if (seq > maxSeq) maxSeq = seq
            }
        }
        action.put("seq", maxSeq + 1)
        kept.put(action)
        p.edit().putString(QUEUE_KEY, kept.toString()).commit()
    }
}
