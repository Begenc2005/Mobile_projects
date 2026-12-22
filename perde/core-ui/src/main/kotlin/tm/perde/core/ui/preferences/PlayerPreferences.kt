package tm.perde.core.ui.preferences

import tm.perde.core.midi.NoteNaming

/** How strongly the touch position changes loudness. */
enum class TouchCurve { Light, Balanced, Firm }

data class PlayerPreferences(
    val naming: NoteNaming = NoteNaming.Letters,
    val a4Hz: Int = DEFAULT_A4,
    val touchCurve: TouchCurve = TouchCurve.Balanced,
) {
    companion object {
        const val DEFAULT_A4 = 440
        const val MIN_A4 = 415
        const val MAX_A4 = 466
    }
}
