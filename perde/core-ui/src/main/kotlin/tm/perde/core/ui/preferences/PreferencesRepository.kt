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
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.OneFingerChord
import tm.perde.core.midi.Scale

@Singleton
class PreferencesRepository @Inject constructor(private val store: DataStore<Preferences>) {

    val preferences: Flow<PlayerPreferences> = store.data.map(::read).distinctUntilChanged()

    suspend fun current(): PlayerPreferences = preferences.first()

    suspend fun update(change: (PlayerPreferences) -> PlayerPreferences) {
        store.edit { stored ->
            val before = read(stored)
            val next = change(before)
            // Until the player chooses one, the naming follows the language.
            if (next.naming != before.naming) stored[NAMING] = next.naming.name
            stored[A4] = next.a4Hz
            stored[CURVE] = next.touchCurve.name
            stored[THEME] = next.theme.name
            stored[INSTRUMENT] = next.instrument.name
            stored[LAYER] = next.layer?.name ?: NONE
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
            stored[WARMTH] = next.sound.warmth
            stored[TREMOLO] = next.sound.tremolo
            stored[TREMOLO_RATE] = next.sound.tremoloRate
            stored[SHIMMER] = next.sound.shimmer
            stored[LAYER_LEVEL] = next.sound.layerLevel
            stored[SUSTAIN_ON] = next.sustainOn
            stored[GROOVE] = next.groove.name
            stored[DRUM_LEVEL] = next.drumLevel
            stored[SCALE] = next.scale?.name ?: NONE
            stored[SCALE_ROOT] = next.scaleRoot
            stored[SCALE_ONLY] = next.scaleOnly
            stored[CHORD] = next.chord?.name ?: NONE
            stored[VIBRATE] = next.vibrate
            stored[GOAL] = next.dailyGoal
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
            layer = InstrumentId.entries.firstOrNull { it.name == p[LAYER] },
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
                warmth = (p[WARMTH] ?: 0f).coerceIn(0f, 1f),
                tremolo = (p[TREMOLO] ?: 0f).coerceIn(0f, 1f),
                tremoloRate = (p[TREMOLO_RATE] ?: sound.tremoloRate).coerceIn(0.5f, 10f),
                shimmer = (p[SHIMMER] ?: 0f).coerceIn(0f, 1f),
                layerLevel = (p[LAYER_LEVEL] ?: sound.layerLevel).coerceIn(0f, 1f),
            ),
            sustainOn = p[SUSTAIN_ON] ?: default.sustainOn,
            layout = enumOr(p[LAYOUT], default.layout),
            transpose = (p[TRANSPOSE] ?: 0).coerceIn(-12, 12),
            reduceMotion = p[CALM] ?: false,
            bpm = (p[BPM] ?: default.bpm).coerceIn(30, 260),
            beatsPerBar = (p[BEATS] ?: default.beatsPerBar).coerceIn(1, 7),
            groove = enumOr(p[GROOVE], default.groove),
            drumLevel = (p[DRUM_LEVEL] ?: default.drumLevel).coerceIn(0f, 1f),
            scale = Scale.entries.firstOrNull { it.name == p[SCALE] },
            scaleRoot = (p[SCALE_ROOT] ?: 0).coerceIn(0, 11),
            scaleOnly = p[SCALE_ONLY] ?: false,
            chord = OneFingerChord.entries.firstOrNull { it.name == p[CHORD] },
            vibrate = p[VIBRATE] ?: false,
            dailyGoal = (p[GOAL] ?: default.dailyGoal).coerceIn(PlayerPreferences.MIN_GOAL, PlayerPreferences.MAX_GOAL),
        )
    }

    /** Do-Re-Mi is what most Turkish, Turkmen and Russian players learn first. */
    private fun defaultNaming(): NoteNaming =
        if (Locale.getDefault().language in setOf("tr", "tk", "ru")) NoteNaming.Solfege else NoteNaming.Letters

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
        val LAYER = stringPreferencesKey("second_instrument")
        val LAYER_LEVEL = floatPreferencesKey("second_level")
        val WARMTH = floatPreferencesKey("warmth")
        val TREMOLO = floatPreferencesKey("tremolo")
        val TREMOLO_RATE = floatPreferencesKey("tremolo_rate")
        val SHIMMER = floatPreferencesKey("shimmer")
        const val NONE = "none"
        val GROOVE = stringPreferencesKey("groove")
        val DRUM_LEVEL = floatPreferencesKey("drum_level")
        val SCALE = stringPreferencesKey("scale")
        val SCALE_ROOT = intPreferencesKey("scale_root")
        val SCALE_ONLY = booleanPreferencesKey("scale_only")
        val CHORD = stringPreferencesKey("one_finger_chord")
        val VIBRATE = booleanPreferencesKey("vibrate")
        val GOAL = intPreferencesKey("daily_goal")
        val SUSTAIN_ON = booleanPreferencesKey("sustain_on")
    }
}
