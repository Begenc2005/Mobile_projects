package tm.tertip.tertip

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.Locale

/** Per-widget settings with a live preview. */
class WidgetConfigActivity : Activity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var cfg: WidgetConfig
    private lateinit var previewHost: FrameLayout
    private lateinit var content: LinearLayout
    private var lang = "en"
    private var dark = true

    private var orange = 0xFFFF8652.toInt()
    private val bgColor get() = if (dark) 0xFF05080C.toInt() else 0xFFF3F5F9.toInt()
    private val cardColor get() = if (dark) 0xFF0D1218.toInt() else 0xFFFFFFFF.toInt()
    private val card2 get() = if (dark) 0xFF161D25.toInt() else 0xFFE9EDF3.toInt()
    private val textColor get() = if (dark) 0xFFE9ECF2.toInt() else 0xFF121722.toInt()
    private val mutedColor get() = if (dark) 0xFF8B94A3.toInt() else 0xFF687385.toInt()

    private val onAccent get() = if (Color.luminance(orange) > 0.33f) 0xFF1A0E08.toInt() else Color.WHITE

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun t(k: String) = WidgetI18n.t(lang, k)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // Keep the widget even if the user backs out (defaults are fine).
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        cfg = WidgetConfig.load(this, widgetId)
        val model = WidgetModel.load(this)
        lang = model?.lang ?: Locale.getDefault().language
        orange = model?.accent ?: orange
        dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        if (!dark && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        build()
    }

    private fun rounded(color: Int, radius: Int, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke > 0) setStroke(dp(stroke), strokeColor)
        }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
    }

    private fun label(s: String) = text(s, 15f, mutedColor, true).apply {
        setPadding(dp(4), dp(22), dp(4), dp(10))
    }

    private fun build() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
            fitsSystemWindows = true
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        scroll.addView(content)
        setContentView(scroll)

        content.addView(text(t("title"), 26f, textColor, true))
        content.addView(text(t("subtitle"), 14f, mutedColor).apply { setPadding(0, dp(2), 0, dp(16)) })

        // preview on a "wallpaper"
        val wall = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF4E54C8.toInt(), 0xFF8F94FB.toInt(), 0xFFFF9A8B.toInt()),
            ).apply { cornerRadius = dp(28).toFloat() }
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        previewHost = FrameLayout(this)
        wall.addView(previewHost, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(236)))
        content.addView(wall, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(text(t("hint"), 12.5f, mutedColor).apply { setPadding(dp(4), dp(10), dp(4), 0) })

        // style
        content.addView(label(t("style")))
        val styles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(styles)
        fun renderStyles() {
            styles.removeAllViews()
            for (s in WidgetConfig.STYLES) {
                val sel = cfg.style == s
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(cardColor, 20, 2, if (sel) orange else Color.TRANSPARENT)
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    setOnClickListener {
                        cfg.style = s
                        renderStyles()
                        refresh()
                    }
                }
                val badge = TextView(this).apply {
                    text = when (s) { "samsung" -> "S"; "xiaomi" -> "mi"; else -> "T" }
                    gravity = Gravity.CENTER
                    textSize = 15f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                    background = rounded(
                        when (s) { "samsung" -> 0xFF1428A0.toInt(); "xiaomi" -> 0xFFFF6900.toInt(); else -> orange },
                        14,
                    )
                }
                row.addView(badge, LinearLayout.LayoutParams(dp(42), dp(42)))
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, 0, 0)
                }
                col.addView(text(t(s), 16f, textColor, true))
                col.addView(text(t(s + "Desc"), 12.5f, mutedColor))
                row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (sel) row.addView(text("✓", 20f, orange, true))
                styles.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(10)
                })
            }
        }
        renderStyles()

        // theme
        content.addView(label(t("theme")))
        val seg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(cardColor, 18)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        content.addView(seg)
        fun renderSeg() {
            seg.removeAllViews()
            for (th in listOf("system", "light", "dark")) {
                val sel = cfg.theme == th
                val b = text(t(th), 14.5f, if (sel) onAccent else textColor, true).apply {
                    gravity = Gravity.CENTER
                    background = rounded(if (sel) orange else Color.TRANSPARENT, 14)
                    setPadding(0, dp(12), 0, dp(12))
                    setOnClickListener {
                        cfg.theme = th
                        renderSeg()
                        refresh()
                    }
                }
                seg.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        renderSeg()

        // opacity
        val opLabel = label("${t("opacity")}  ·  ${cfg.opacity}%")
        content.addView(opLabel)
        val seek = SeekBar(this).apply {
            max = 100
            progress = cfg.opacity
            progressTintList = ColorStateList.valueOf(orange)
            thumbTintList = ColorStateList.valueOf(orange)
            progressBackgroundTintList = ColorStateList.valueOf(mutedColor)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    cfg.opacity = p
                    opLabel.text = "${t("opacity")}  ·  $p%"
                    refresh()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        content.addView(seek.apply {
            background = rounded(cardColor, 18)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        })

        // accent
        content.addView(label(t("accent")))
        val accScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val acc = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        accScroll.addView(acc)
        content.addView(accScroll)
        fun renderAcc() {
            acc.removeAllViews()
            for (c in WidgetConfig.ACCENTS) {
                val sel = cfg.accent == c
                val shown = if (c == 0) WidgetRenderer.palette(this, cfg.copy(accent = 0)).accent else c
                val v = TextView(this).apply {
                    gravity = Gravity.CENTER
                    text = if (c == 0) "A" else if (sel) "✓" else ""
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(shown)
                        setStroke(dp(if (sel) 4 else 0), textColor)
                    }
                    setOnClickListener {
                        cfg.accent = c
                        renderAcc()
                        refresh()
                    }
                }
                acc.addView(v, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(10) })
            }
        }
        renderAcc()

        // toggles
        val toggles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(cardColor, 20)
            setPadding(dp(18), dp(6), dp(10), dp(6))
        }
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(18)))
        content.addView(toggles)
        fun toggle(key: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
            }
            row.addView(text(t(key), 15.5f, textColor), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val sw = Switch(this).apply {
                isChecked = get()
                thumbTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(orange, if (dark) 0xFFB0B6C0.toInt() else Color.WHITE),
                )
                trackTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf((orange and 0x00FFFFFF) or 0x88000000.toInt(), card2),
                )
                setOnCheckedChangeListener { _, v ->
                    set(v)
                    refresh()
                }
            }
            row.addView(sw)
            row.setOnClickListener { sw.isChecked = !sw.isChecked }
            toggles.addView(row)
        }
        toggle("header", { cfg.header }, { cfg.header = it })
        toggle("hideDone", { cfg.hideDone }, { cfg.hideDone = it })
        toggle("habitColors", { cfg.habitColors }, { cfg.habitColors = it })

        // save
        val save = text(t("save"), 18f, onAccent, true).apply {
            gravity = Gravity.CENTER
            background = rounded(orange, 20)
            setPadding(0, dp(18), 0, dp(18))
            elevation = dp(6).toFloat()
            setOnClickListener { saveAndFinish() }
        }
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(24)))
        content.addView(save)

        previewHost.post { refresh() }
    }

    private fun refresh() {
        try {
            val d = resources.displayMetrics.density
            val w = (previewHost.width / d).toInt().takeIf { it > 0 } ?: 320
            val h = (previewHost.height / d).toInt().takeIf { it > 0 } ?: 236
            val rv = WidgetRenderer.render(this, widgetId, cfg, intArrayOf(w, h), preview = true)
            previewHost.removeAllViews()
            val v = rv.apply(applicationContext, previewHost)
            v.alpha = 0f
            previewHost.addView(v)
            v.animate().alpha(1f).setDuration(180).start()
        } catch (e: Exception) {
            android.util.Log.e("TertipWidget", "preview failed", e)
        }
    }

    private fun saveAndFinish() {
        cfg.save(this, widgetId)
        val mgr = AppWidgetManager.getInstance(this)
        TertipWidgetProvider.update(this, mgr, widgetId)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}
