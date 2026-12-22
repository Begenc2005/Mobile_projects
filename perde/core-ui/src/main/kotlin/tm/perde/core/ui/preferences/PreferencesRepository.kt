package tm.perde.core.ui.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming

@Singleton
class PreferencesRepository @Inject constructor(private val store: DataStore<Preferences>) {

    val preferences: Flow<PlayerPreferences> = store.data.map(::read).distinctUntilChanged()

    suspend fun current(): PlayerPreferences = preferences.first()

    suspend fun update(change: (PlayerPreferences) -> PlayerPreferences) {
        store.edit { stored ->
            val next = change(read(stored))
            stored[NAMING] = next.naming.name
            stored[A4] = next.a4Hz
            stored[CURVE] = next.touchCurve.name
            stored[THEME] = next.theme.name
            stored[INSTRUMENT] = next.instrument.name
            stored[LAYOUT] = next.layout.name
            stored[TRANSPOSE] = next.transpose
            stored[CALM] = next.reduceMotion
            stored[BPM] = next.bpm
            stored[BEATS] = next.beatsPerBar
            stored[SPACE] = next.sound.space.name
            stored[REVERB] = next.sound.reverb
            stored[CHORUS] = next.sound.chorus
            stored[ECHO] = next.sound.echo
            stored[ECHO_TIME] = next.sound.echoSeconds
            stored[BASS] = next.sound.bass
            stored[MID] = next.sound.mid
            stored[TREBLE] = next.sound.treble
            stored[SUSTAIN] = next.sound.sustain
            stored[RESONANCE] = next.sound.resonance
            stored[SUSTAIN_ON] = next.sustainOn
        }
    }

    private fun read(p: Preferences): PlayerPreferences {
        val default = PlayerPreferences()
        val sound = SoundSettings()
        return PlayerPreferences(
            naming = enumOr(p[NAMING], defaultNaming()),
            a4Hz = (p[A4] ?: default.a4Hz)
                .coerceIn(PlayerPreferences.MIN_A4, PlayerPreferences.MAX_A4),
            touchCurve = enumOr(p[CURVE], default.touchCurve),
            theme = enumOr(p[THEME], default.theme),
            instrument = enumOr(p[INSTRUMENT], default.instrument),
            sound = SoundSettings(
                space = enumOr(p[SPACE], sound.space),
                reverb = (p[REVERB] ?: sound.reverb).coerceIn(0f, 1f),
                chorus = (p[CHORUS] ?: sound.chorus).coerceIn(0f, 1f),
                echo = (p[ECHO] ?: sound.echo).coerceIn(0f, 1f),
                echoSeconds = (p[ECHO_TIME] ?: sound.echoSeconds).coerceIn(0.1f, 1f),
                bass = (p[BASS] ?: 0f).coerceIn(-12f, 12f),
                mid = (p[MID] ?: 0f).coerceIn(-12f, 12f),
                treble = (p[TREBLE] ?: 0f).coerceIn(-12f, 12f),
                sustain = (p[SUSTAIN] ?: sound.sustain).coerceIn(0f, 1f),
                resonance = (p[RESONANCE] ?: sound.resonance).coerceIn(0f, 1f),
            ),
            sustainOn = p[SUSTAIN_ON] ?: default.sustainOn,
            layout = enumOr(p[LAYOUT], default.layout),
            transpose = (p[TRANSPOSE] ?: 0).coerceIn(-12, 12),
            reduceMotion = p[CALM] ?: false,
            bpm = (p[BPM] ?: default.bpm).coerceIn(30, 260),
            beatsPerBar = (p[BEATS] ?: default.beatsPerBar).coerceIn(1, 7),
        )
    }

    /** Do-Re-Mi is what most Turkish players learn first. */
    private fun defaultNaming(): NoteNaming =
        if (Locale.getDefault().language == "tr") NoteNaming.Solfege else NoteNaming.Letters

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    private companion object {
        val NAMING = stringPreferencesKey("note_naming")
        val A4 = intPreferencesKey("a4_hz")
        val CURVE = stringPreferencesKey("touch_curve")
        val THEME = stringPreferencesKey("theme")
        val INSTRUMENT = stringPreferencesKey("instrument")
        val LAYOUT = stringPreferencesKey("layout")
        val TRANSPOSE = intPreferencesKey("transpose")
        val CALM = booleanPreferencesKey("reduce_motion")
        val BPM = intPreferencesKey("bpm")
        val BEATS = intPreferencesKey("beats_per_bar")
        val SPACE = stringPreferencesKey("reverb_space")
        val REVERB = floatPreferencesKey("reverb")
        val CHORUS = floatPreferencesKey("chorus")
        val ECHO = floatPreferencesKey("echo")
        val ECHO_TIME = floatPreferencesKey("echo_time")
        val BASS = floatPreferencesKey("bass")
        val MID = floatPreferencesKey("mid")
        val TREBLE = floatPreferencesKey("treble")
        val SUSTAIN = floatPreferencesKey("sustain_level")
        val RESONANCE = floatPreferencesKey("resonance")
        val SUSTAIN_ON = booleanPreferencesKey("sustain_on")
    }
}
