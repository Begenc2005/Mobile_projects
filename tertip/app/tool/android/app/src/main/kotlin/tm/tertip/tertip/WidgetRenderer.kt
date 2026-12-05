package tm.tertip.tertip

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

object WidgetRenderer {
    const val MAX_ROWS = 6

    class Palette(
        val bg: Int,
        val text: Int,
        val sub: Int,
        val card: Int,
        val accent: Int,
        val neutral: Int,
        val dark: Boolean,
    )

    fun isDark(ctx: Context, cfg: WidgetConfig): Boolean = when (cfg.theme) {
        "dark" -> true
        "light" -> false
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    fun palette(ctx: Context, cfg: WidgetConfig): Palette {
        val dark = isDark(ctx, cfg)
        val custom = cfg.accent
        val appAccent = WidgetModel.load(ctx)?.accent ?: 0xFFFF8652.toInt()
        return when (cfg.style) {
            "samsung" -> if (dark) Palette(
                0xFF252525.toInt(), 0xFFFAFAFA.toInt(), 0xFF9A9A9F.toInt(), 0xFF333333.toInt(),
                if (custom != 0) custom else 0xFF5EA2FF.toInt(), 0xFF6E6E73.toInt(), true,
            ) else Palette(
                0xFFFCFCFC.toInt(), 0xFF1C1C1E.toInt(), 0xFF8E8E93.toInt(), 0xFFF2F2F4.toInt(),
                if (custom != 0) custom else 0xFF3E91FF.toInt(), 0xFFB4B4B9.toInt(), false,
            )
            "xiaomi" -> if (dark) Palette(
                0xFF1C1C1E.toInt(), 0xFFFFFFFF.toInt(), 0xFF8E8E93.toInt(), 0xFF2C2C2E.toInt(),
                if (custom != 0) custom else 0xFF3482FF.toInt(), 0xFF5A5A5F.toInt(), true,
            ) else Palette(
                0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF8C8C8C.toInt(), 0xFFF3F4F7.toInt(),
                if (custom != 0) custom else 0xFF3482FF.toInt(), 0xFFC7C7CC.toInt(), false,
            )
            else -> if (dark) Palette(
                0xFF0D1218.toInt(), 0xFFE9ECF2.toInt(), 0xFF8B94A3.toInt(), 0xFF161D25.toInt(),
                if (custom != 0) custom else appAccent, 0xFF3A4350.toInt(), true,
            ) else Palette(
                0xFFFFFFFF.toInt(), 0xFF121722.toInt(), 0xFF687385.toInt(), 0xFFEEF1F5.toInt(),
                if (custom != 0) custom else appAccent, 0xFFC3CAD5.toInt(), false,
            )
        }
    }

    private fun layoutFor(style: String) = when (style) {
        "samsung" -> R.layout.tw_samsung
        "xiaomi" -> R.layout.tw_xiaomi
        else -> R.layout.tw_tertip
    }

    // Approximate sizes (dp) used to decide how many rows fit.
    private fun metrics(style: String): Triple<Int, Int, Int> = when (style) { // pad, header, row
        "samsung" -> Triple(18, 50, 46)
        "xiaomi" -> Triple(14, 74, 56)
        else -> Triple(14, 58, 58)
    }

    fun sizeDp(ctx: Context, mgr: AppWidgetManager, id: Int): IntArray {
        val o = mgr.getAppWidgetOptions(id)
        val portrait = ctx.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val w = if (portrait) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val h = if (portrait) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        return intArrayOf(if (w > 0) w else 320, if (h > 0) h else 220)
    }

    fun blend(fg: Int, bg: Int, a: Float): Int {
        val r = (Color.red(fg) * a + Color.red(bg) * (1 - a)).toInt()
        val g = (Color.green(fg) * a + Color.green(bg) * (1 - a)).toInt()
        val b = (Color.blue(fg) * a + Color.blue(bg) * (1 - a)).toInt()
        return Color.rgb(r, g, b)
    }

    private fun onColor(c: Int): Int {
        val l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255
        return if (l > 0.62) 0xFF0B0F14.toInt() else Color.WHITE
    }

    private fun clock(sec: Int, forceHours: Boolean = false): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0 || forceHours) String.format("%02d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    fun openAppIntent(ctx: Context): PendingIntent? {
        val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return null
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        return PendingIntent.getActivity(ctx, 7001, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun tapIntent(ctx: Context, widgetId: Int, row: Int, habitId: String): PendingIntent {
        val i = Intent(ctx, TertipWidgetProvider::class.java)
            .setAction(TertipWidgetProvider.ACTION_TAP)
            .setData(Uri.parse("tertip://tap/$widgetId/$row/${Uri.encode(habitId)}"))
            .putExtra(TertipWidgetProvider.EXTRA_HABIT, habitId)
        return PendingIntent.getBroadcast(ctx, widgetId * 16 + row, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun configIntent(ctx: Context, widgetId: Int): PendingIntent {
        val i = Intent(ctx, WidgetConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .setData(Uri.parse("tertip://config/$widgetId"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, 9000 + widgetId, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun barBitmap(ctx: Context, widthDp: Int, progress: Float, color: Int): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val w = max(40, (widthDp * d).toInt())
        val h = max(4, (6 * d).toInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = (color and 0x00FFFFFF) or 0x33000000
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
        if (progress > 0f) {
            p.color = color
            c.drawRoundRect(RectF(0f, 0f, max(h.toFloat(), w * progress), h.toFloat()), h / 2f, h / 2f, p)
        }
        return bmp
    }

    private fun ringBitmap(ctx: Context, sizeDp: Int, progress: Float, color: Int): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val s = (sizeDp * d).toInt()
        val stroke = 6 * d
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        val r = RectF(stroke / 2, stroke / 2, s - stroke / 2, s - stroke / 2)
        p.color = (color and 0x00FFFFFF) or 0x2A000000
        c.drawArc(r, 0f, 360f, false, p)
        if (progress > 0f) {
            p.color = color
            c.drawArc(r, -90f, 360f * min(1f, progress), false, p)
        }
        return bmp
    }

    /** Builds the widget. [preview] disables click handlers (config screen). */
    fun render(ctx: Context, widgetId: Int, cfg: WidgetConfig, size: IntArray, preview: Boolean = false): RemoteViews {
        val pal = palette(ctx, cfg)
        val rv = RemoteViews(ctx.packageName, layoutFor(cfg.style))
        val model = WidgetModel.load(ctx)
        val today = WidgetModel.dateKey()
        val cal = Calendar.getInstance()

        // background
        rv.setInt(R.id.bg, "setColorFilter", pal.bg)
        rv.setInt(R.id.bg, "setImageAlpha", (cfg.opacity.coerceIn(0, 100) * 255 / 100))

        // header
        rv.setViewVisibility(R.id.header, if (cfg.header) View.VISIBLE else View.GONE)
        rv.setTextColor(R.id.h_title, pal.text)
        rv.setTextColor(R.id.h_date, pal.sub)
        rv.setInt(R.id.h_icon, "setColorFilter", pal.accent)
        rv.setInt(R.id.h_gear, "setColorFilter", pal.sub)
        if (!preview) {
            rv.setOnClickPendingIntent(R.id.h_gear, configIntent(ctx, widgetId))
            openAppIntent(ctx)?.let {
                rv.setOnClickPendingIntent(R.id.h_title, it)
                rv.setOnClickPendingIntent(R.id.empty, it)
            }
        }

        val ids = model?.idsFor(today)
        val all = ids?.mapNotNull { model.habit(it) } ?: emptyList()
        val states = all.map { h ->
            val v = model!!.value(h, today)
            Triple(h, v, model.isDone(h, v))
        }
        val done = states.count { it.third }
        val total = states.size
        val progress = if (total == 0) 0f else done.toFloat() / total

        rv.setTextViewText(R.id.h_title, model?.str("today", "Today") ?: "Today")
        val dateLine = if (model != null) {
            "${model.weekdayShort(cal)}, ${cal.get(Calendar.DAY_OF_MONTH)} ${model.monthShort(cal.get(Calendar.MONTH) + 1)}"
        } else {
            java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()).format(cal.time)
        }
        if (cfg.style == "samsung") {
            val tpl = model?.str("done", "{a} of {b} done") ?: "{a} of {b} done"
            rv.setTextViewText(R.id.h_date, if (total == 0) dateLine else tpl.replace("{a}", "$done").replace("{b}", "$total"))
            rv.setTextViewText(R.id.h_count, "$done/$total")
            rv.setTextColor(R.id.h_count, pal.accent)
        } else {
            rv.setTextViewText(R.id.h_date, dateLine)
            rv.setTextViewText(R.id.h_count, if (total == 0) "—" else "$done/$total")
            rv.setTextColor(R.id.h_count, if (cfg.style == "xiaomi") pal.text else pal.accent)
        }
        val (pad, headerH, rowH) = metrics(cfg.style)
        when (cfg.style) {
            "xiaomi" -> rv.setImageViewBitmap(R.id.h_prog, ringBitmap(ctx, 58, progress, pal.accent))
            "tertip" -> rv.setImageViewBitmap(R.id.h_prog, barBitmap(ctx, size[0] - pad * 2, progress, pal.accent))
            else -> {}
        }

        // rows
        val visible = if (cfg.hideDone) states.filter { !it.third } else states
        val avail = size[1] - pad * 2 - (if (cfg.header) headerH else 0)
        val margin = if (cfg.style == "samsung") 0 else 6
        var maxRows = ((avail + margin) / rowH).coerceIn(1, MAX_ROWS)
        if (visible.size > maxRows) maxRows = ((avail + margin - 16) / rowH).coerceIn(1, MAX_ROWS)
        val shown = visible.take(maxRows)

        val emptyText = when {
            model == null || ids == null -> model?.str("sync", "Open Tertip once to sync") ?: "Open Tertip once to sync"
            total == 0 -> model.str("empty", "No habits for today")
            visible.isEmpty() -> model.str("allDone", "All done! 🎉")
            else -> null
        }
        rv.setViewVisibility(R.id.empty, if (emptyText != null) View.VISIBLE else View.GONE)
        if (emptyText != null) {
            rv.setTextViewText(R.id.empty, emptyText)
            rv.setTextColor(R.id.empty, pal.sub)
        }
        val more = visible.size - shown.size
        rv.setViewVisibility(R.id.more, if (more > 0) View.VISIBLE else View.GONE)
        if (more > 0) {
            rv.setTextViewText(R.id.more, (model?.str("more", "+{n} more") ?: "+{n} more").replace("{n}", "$more"))
            rv.setTextColor(R.id.more, pal.sub)
            if (!preview) openAppIntent(ctx)?.let { rv.setOnClickPendingIntent(R.id.more, it) }
        }

        for (i in 0 until MAX_ROWS) {
            val rowId = RowIds.row[i]
            if (i >= shown.size) {
                rv.setViewVisibility(rowId, View.GONE)
                continue
            }
            rv.setViewVisibility(rowId, View.VISIBLE)
            val (h, v, isDone) = shown[i]
            renderRow(ctx, rv, i, h, v, isDone, model!!, today, pal, cfg, widgetId, preview)
        }
        return rv
    }

    private fun renderRow(
        ctx: Context, rv: RemoteViews, i: Int, h: WidgetHabit, v: Int, isDone: Boolean,
        m: WidgetModel, today: String, pal: Palette, cfg: WidgetConfig, widgetId: Int, preview: Boolean,
    ) {
        val color = if (cfg.habitColors) h.color else pal.accent
        val running = m.isRunning(h.id, today)
        val skipped = m.isSkipped(h.id, today)
        val failedQuit = h.quit && v > 0

        // row background
        val bgId = RowIds.bg[i]
        when (cfg.style) {
            "tertip" -> {
                rv.setInt(bgId, "setColorFilter", if (isDone && !h.quit) pal.card else blend(color, pal.bg, if (pal.dark) 0.2f else 0.13f))
                rv.setInt(bgId, "setImageAlpha", max(110, cfg.opacity * 255 / 100))
            }
            "xiaomi" -> {
                rv.setInt(bgId, "setColorFilter", pal.card)
                rv.setInt(bgId, "setImageAlpha", max(120, cfg.opacity * 255 / 100))
            }
        }

        // avatar
        val dotId = RowIds.dot[i]
        val avId = RowIds.av[i]
        if (cfg.style == "samsung" && h.emoji.isNotEmpty()) {
            rv.setViewVisibility(dotId, View.INVISIBLE)
        } else {
            rv.setViewVisibility(dotId, View.VISIBLE)
            rv.setInt(dotId, "setColorFilter", color)
        }
        rv.setTextViewText(avId, if (h.emoji.isNotEmpty()) h.emoji else h.initial)
        rv.setTextColor(avId, onColor(color))

        // texts
        val titleId = RowIds.title[i]
        val subId = RowIds.sub[i]
        val chronoId = RowIds.chrono[i]
        rv.setTextViewText(titleId, h.name)
        rv.setTextColor(titleId, if (isDone && !h.quit) pal.sub else pal.text)
        rv.setTextColor(subId, if (failedQuit) color else pal.sub)
        val target = clock(h.target, forceHours = true)
        val sub = when {
            skipped -> m.str("skipped", "Skipped")
            h.quit -> if (failedQuit) m.str("slipped", "Slipped") else
                if (h.streak > 0) "${m.str("clean", "Clean")} · 🔥 ${h.streak}" else m.str("clean", "Clean")
            h.track == "amount" -> "$v/${h.target} ${h.unit}"
            h.track == "time" -> "${clock(v)} / $target"
            isDone -> "✓ ${m.str("completed", "Completed")}"
            h.streak > 0 -> "🔥 ${h.streak}"
            else -> m.str("todo", "Tap to complete")
        }
        rv.setTextViewText(subId, sub)
        if (running) {
            rv.setViewVisibility(subId, View.GONE)
            rv.setViewVisibility(chronoId, View.VISIBLE)
            rv.setTextColor(chronoId, color)
            val base = SystemClock.elapsedRealtime() - v * 1000L
            rv.setChronometer(chronoId, base, "%s / $target", true)
        } else {
            rv.setViewVisibility(subId, View.VISIBLE)
            rv.setViewVisibility(chronoId, View.GONE)
            rv.setChronometer(chronoId, SystemClock.elapsedRealtime(), null, false)
        }

        // action button
        val actBg = RowIds.actBg[i]
        val act = RowIds.act[i]
        val filled: Boolean
        val icon: Int
        when {
            skipped -> { filled = false; icon = R.drawable.tw_skip }
            h.quit -> { filled = failedQuit; icon = if (failedQuit) R.drawable.tw_close else R.drawable.tw_check }
            h.track == "amount" -> { filled = isDone; icon = if (isDone) R.drawable.tw_check else R.drawable.tw_plus }
            h.track == "time" -> { filled = running || isDone; icon = if (running) R.drawable.tw_pause else if (isDone) R.drawable.tw_check else R.drawable.tw_play }
            else -> { filled = isDone; icon = R.drawable.tw_check }
        }
        val ringColor = if (cfg.style == "samsung" && !filled && !h.quit) pal.neutral else color
        rv.setImageViewResource(actBg, if (filled) R.drawable.tw_circle else R.drawable.tw_ring)
        rv.setInt(actBg, "setColorFilter", ringColor)
        rv.setImageViewResource(act, icon)
        val showIcon = filled || h.track != "task" || h.quit || skipped
        rv.setViewVisibility(act, if (showIcon) View.VISIBLE else View.INVISIBLE)
        rv.setInt(act, "setColorFilter", if (filled) onColor(ringColor) else (if (h.quit) blend(color, pal.bg, 0.55f) else color))

        if (!preview) {
            rv.setOnClickPendingIntent(RowIds.btn[i], tapIntent(ctx, widgetId, i, h.id))
            openAppIntent(ctx)?.let { rv.setOnClickPendingIntent(RowIds.body[i], it) }
        }
    }
}
