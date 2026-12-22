package tm.perde.core.ui.preferences

import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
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
    val sound: SoundSettings = SoundSettings(),
    val layout: KeyboardLayout = KeyboardLayout.Single,
    val transpose: Int = 0,
    /** The sustain pedal of free play, remembered between visits. */
    val sustainOn: Boolean = true,
    val reduceMotion: Boolean = false,
    val bpm: Int = 90,
    val beatsPerBar: Int = 4,
) {
    companion object {
        const val DEFAULT_A4 = 440
        const val MIN_A4 = 415
        const val MAX_A4 = 466
    }
}
