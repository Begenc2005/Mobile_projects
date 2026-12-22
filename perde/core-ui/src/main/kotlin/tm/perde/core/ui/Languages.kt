package tm.perde.core.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.Locale

/** The languages the app speaks. [ownName] is how its speakers find it in a list. */
enum class Language(val tag: String, val ownName: String) {
    English("en", "English"),
    Russian("ru", "Русский"),
    Turkish("tr", "Türkçe"),
    Turkmen("tk", "Türkmençe"),
}

/**
 * The language of the app, which may differ from that of the phone. Android 13 and newer keep the
 * choice themselves and also offer it in the system settings; older versions need our help.
 */
object Languages {
    private const val FILE = "language"
    private const val KEY = "tag"

    /** Null follows the phone. */
    fun chosen(context: Context): Language? {
        val tag = if (Build.VERSION.SDK_INT >= 33) {
            manager(context).applicationLocales.let { if (it.isEmpty) null else it[0].language }
        } else {
            stored(context)
        }
        return Language.entries.firstOrNull { it.tag == tag }
    }

    fun choose(activity: Activity, language: Language?) {
        Log.i("Perde", "language: ${language?.tag ?: "as the phone"}")
        if (Build.VERSION.SDK_INT >= 33) {
            // The system restarts the activity in the new language.
            manager(activity).applicationLocales =
                if (language == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
        } else {
            activity.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, language?.tag).commit()
            activity.recreate()
        }
    }

    /**
     * What an activity has to override to speak the chosen language, or null if nothing. Call it
     * while the base context is being attached, before anything asks for resources.
     */
    fun configurationFor(base: Context): Configuration? {
        if (Build.VERSION.SDK_INT >= 33) return null
        val tag = stored(base)
        // Dates, numbers and note names follow the default locale of the process.
        LocaleList.setDefault(if (tag == null) Resources.getSystem().configuration.locales else LocaleList.forLanguageTags(tag))
        if (tag == null) return null
        return Configuration().apply {
            fontScale = 0f // "not set": the text size of the phone stays in force
            setLocale(Locale.forLanguageTag(tag))
        }
    }

    private fun stored(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

    @RequiresApi(33)
    private fun manager(context: Context) = context.getSystemService(LocaleManager::class.java)
}
