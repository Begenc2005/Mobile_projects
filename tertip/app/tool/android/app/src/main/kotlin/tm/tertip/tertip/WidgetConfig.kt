package tm.tertip.tertip

import android.content.Context
import android.os.Build
import org.json.JSONObject

/** Per-widget appearance settings (edited in WidgetConfigActivity). */
data class WidgetConfig(
    var style: String = defaultStyle(),
    var theme: String = "system",
    var opacity: Int = 100,
    var accent: Int = 0,
    var header: Boolean = true,
    var hideDone: Boolean = false,
    var habitColors: Boolean = true,
) {
    companion object {
        private const val PREFS = "tertip_widget_cfg"

        val STYLES = listOf("tertip", "samsung", "xiaomi")

        val ACCENTS = listOf(
            0, // style default
            0xFFFF8652.toInt(), 0xFF3E91FF.toInt(), 0xFF34C759.toInt(), 0xFF8E5CF7.toInt(),
            0xFFFF5C8A.toInt(), 0xFFFF453A.toInt(), 0xFF00BFA5.toInt(), 0xFFFFB300.toInt(),
        )

        fun defaultStyle(): String {
            val m = (Build.MANUFACTURER ?: "").lowercase()
            return when {
                m.contains("samsung") -> "samsung"
                m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "xiaomi"
                else -> "tertip"
            }
        }

        fun load(ctx: Context, id: Int): WidgetConfig {
            val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("w_$id", null)
                ?: return WidgetConfig()
            return try {
                val o = JSONObject(raw)
                WidgetConfig(
                    style = o.optString("style", defaultStyle()),
                    theme = o.optString("theme", "system"),
                    opacity = o.optInt("opacity", 100),
                    accent = o.optInt("accent", 0),
                    header = o.optBoolean("header", true),
                    hideDone = o.optBoolean("hideDone", false),
                    habitColors = o.optBoolean("habitColors", true),
                )
            } catch (e: Exception) {
                WidgetConfig()
            }
        }

        fun delete(ctx: Context, id: Int) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("w_$id").apply()
        }
    }

    fun save(ctx: Context, id: Int) {
        val o = JSONObject()
            .put("style", style).put("theme", theme).put("opacity", opacity).put("accent", accent)
            .put("header", header).put("hideDone", hideDone).put("habitColors", habitColors)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("w_$id", o.toString()).apply()
    }
}
