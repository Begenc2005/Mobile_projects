package tm.perde.core.ui.preferences

import tm.perde.core.audio.Groove
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.OneFingerChord
import tm.perde.core.midi.Scale
import tm.perde.core.midi.Tonality
import tm.perde.core.ui.theme.ThemeId

/** How strongly the touch position changes loudness. */
enum class TouchCurve { Light, Balanced, Firm }

/** Single row, two rows with their own ranges, or two rows facing each other. */
enum class KeyboardLayout { Single, Double, Duet }

data class PlayerPreferences(
    val naming: NoteNaming = NoteNaming.Letters,
    val a4Hz: Int = DEFAULT_A4,
    val touchCurve: TouchCurve = TouchCurve.Balanced,
    val theme: ThemeId = ThemeId.ConcertHall,
    val instrument: InstrumentId = InstrumentId.ConcertGrand,
    /** A second instrument that sounds along, or none. */
    val layer: InstrumentId? = null,
    val sound: SoundSettings = SoundSettings(),
    val layout: KeyboardLayout = KeyboardLayout.Single,
    val transpose: Int = 0,
    /** The sustain pedal of free play, remembered between visits. */
    val sustainOn: Boolean = true,
    val reduceMotion: Boolean = false,
    val bpm: Int = 90,
    val beatsPerBar: Int = 4,
    val groove: Groove = Groove.Click,
    /** Loudness of the metronome and the drums, 0..1. */
    val drumLevel: Float = 0.7f,
    /** The scale that is marked on the keys, or none. */
    val scale: Scale? = null,
    /** Root of the scale, 0 = C .. 11 = B. */
    val scaleRoot: Int = 0,
    /** Keys outside the scale stay silent. */
    val scaleOnly: Boolean = false,
    /** What one finger plays instead of a single note. */
    val chord: OneFingerChord? = null,
    val vibrate: Boolean = false,
    /** Minutes of playing a day that the player aims for. */
    val dailyGoal: Int = 15,
) {
    val tonality: Tonality? get() = scale?.let { Tonality(scaleRoot, it) }

    companion object {
        const val DEFAULT_A4 = 440
        const val MIN_A4 = 415
        const val MAX_A4 = 466
        const val MIN_GOAL = 5
        const val MAX_GOAL = 120
    }
}
