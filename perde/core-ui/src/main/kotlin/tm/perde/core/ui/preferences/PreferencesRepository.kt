package tm.perde.core.ui.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tm.perde.core.midi.NoteNaming

@Singleton
class PreferencesRepository @Inject constructor(private val store: DataStore<Preferences>) {

    val preferences: Flow<PlayerPreferences> = store.data.map { stored ->
        PlayerPreferences(
            naming = enumOrNull<NoteNaming>(stored[NAMING]) ?: defaultNaming(),
            a4Hz = (stored[A4] ?: PlayerPreferences.DEFAULT_A4)
                .coerceIn(PlayerPreferences.MIN_A4, PlayerPreferences.MAX_A4),
            touchCurve = enumOrNull<TouchCurve>(stored[CURVE]) ?: TouchCurve.Balanced,
        )
    }.distinctUntilChanged()

    suspend fun setNaming(value: NoteNaming) {
        store.edit { it[NAMING] = value.name }
    }

    suspend fun setA4(value: Int) {
        store.edit {
            it[A4] = value.coerceIn(PlayerPreferences.MIN_A4, PlayerPreferences.MAX_A4)
        }
    }

    suspend fun setTouchCurve(value: TouchCurve) {
        store.edit { it[CURVE] = value.name }
    }

    /** Do-Re-Mi is what most Turkish players learn first. */
    private fun defaultNaming(): NoteNaming =
        if (Locale.getDefault().language == "tr") NoteNaming.Solfege else NoteNaming.Letters

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
        enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        val NAMING = stringPreferencesKey("note_naming")
        val A4 = intPreferencesKey("a4_hz")
        val CURVE = stringPreferencesKey("touch_curve")
    }
}
