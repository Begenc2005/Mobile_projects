package tm.perde.core.midi

/** MIDI note numbers of a full-size piano. Middle C (C4) is 60. */
object PianoRange {
    const val FIRST = 21
    const val LAST = 108
    const val KEY_COUNT = LAST - FIRST + 1
    const val WHITE_COUNT = 52
}

enum class NoteNaming { Solfege, Letters, Off }

private val letterNames = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
private val solfegeNames =
    arrayOf("Do", "Do♯", "Re", "Re♯", "Mi", "Fa", "Fa♯", "Sol", "Sol♯", "La", "La♯", "Si")

/** Bit n is set when pitch class n is a black key. */
private const val BLACK_KEYS = 0b010101001010

fun isBlackKey(note: Int): Boolean = (BLACK_KEYS shr Math.floorMod(note, 12)) and 1 == 1

/** Octave in scientific pitch notation: 60 is in octave 4. */
fun octaveOf(note: Int): Int = Math.floorDiv(note, 12) - 1

/** Name without the octave, or an empty string when naming is off. */
fun pitchName(note: Int, naming: NoteNaming): String = when (naming) {
    NoteNaming.Solfege -> solfegeNames[Math.floorMod(note, 12)]
    NoteNaming.Letters -> letterNames[Math.floorMod(note, 12)]
    NoteNaming.Off -> ""
}
