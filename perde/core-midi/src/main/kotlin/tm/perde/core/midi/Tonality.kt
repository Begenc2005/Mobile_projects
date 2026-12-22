package tm.perde.core.midi

/** Scales to light up on the keys, as distances from the root in semitones. */
enum class Scale(vararg steps: Int) {
    Major(0, 2, 4, 5, 7, 9, 11),
    Minor(0, 2, 3, 5, 7, 8, 10),
    HarmonicMinor(0, 2, 3, 5, 7, 8, 11),
    MajorPentatonic(0, 2, 4, 7, 9),
    MinorPentatonic(0, 3, 5, 7, 10),
    Blues(0, 3, 5, 6, 7, 10),
    Dorian(0, 2, 3, 5, 7, 9, 10),
    Mixolydian(0, 2, 4, 5, 7, 9, 10),

    /** Phrygian dominant, the sound of Hicaz as far as twelve equal steps can carry it. */
    Hijaz(0, 1, 4, 5, 7, 8, 10);

    val steps: List<Int> = steps.toList()

    /** Bit n is set when the step n above the root belongs to the scale. */
    internal val mask = steps.fold(0) { m, s -> m or (1 shl s) }

    /** Where the chords of a five-note scale come from. */
    internal val parent: Scale
        get() = when (this) {
            MajorPentatonic -> Major
            MinorPentatonic, Blues -> Minor
            else -> this
        }
}

/** A scale on a root note, 0 = C .. 11 = B. */
data class Tonality(val root: Int, val scale: Scale) {
    operator fun contains(note: Int): Boolean = (scale.mask shr Math.floorMod(note - root, 12)) and 1 == 1

    /** The chord that belongs on [note] in this key: every other note of the scale, three times. */
    fun chordOn(note: Int): List<Int> {
        val steps = scale.parent.steps
        val degree = steps.indexOf(Math.floorMod(note - root, 12))
        if (degree < 0) return listOf(note)
        return listOf(0, 2, 4).map { up ->
            val at = degree + up
            note + steps[at % steps.size] + 12 * (at / steps.size) - steps[degree]
        }
    }
}

/** What one finger plays when it plays a whole chord. */
enum class OneFingerChord(vararg above: Int) {
    /** Fits the chosen scale, or C major without one. */
    Fitting,
    Major(0, 4, 7),
    Minor(0, 3, 7),
    Seventh(0, 4, 7, 10),
    MajorSeventh(0, 4, 7, 11),
    MinorSeventh(0, 3, 7, 10),
    Fourth(0, 5, 7),
    Diminished(0, 3, 6),
    Octave(0, 12);

    private val above: List<Int> = above.toList()

    fun notes(key: Int, tonality: Tonality?): List<Int> {
        val notes = if (this == Fitting) (tonality ?: Tonality(0, Scale.Major)).chordOn(key) else above.map { key + it }
        return notes.filter { it <= PianoRange.LAST }
    }
}

/**
 * Stands between the fingers and the piano: turns one key into a chord and keeps keys outside the
 * scale silent. With everything off it passes notes straight on.
 */
class HelpedKeys(private val out: NoteSink) : NoteSink {
    var tonality: Tonality? = null
    var muteOthers = false
    var chord: OneFingerChord? = null

    /** Called for every key that sounds, after the sound is on its way. */
    var onStrike: () -> Unit = {}

    private val playing = arrayOfNulls<List<Int>>(128)
    private val holders = IntArray(128)

    override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
        val tonality = tonality
        if (muteOthers && tonality != null && note !in tonality) return
        noteOff(note)
        val notes = chord?.notes(note, tonality) ?: listOf(note)
        playing[note] = notes
        for (n in notes) {
            // Two fingers may want the same string: it is struck again, but let go only once.
            if (holders[n]++ > 0) out.noteOff(n)
            out.noteOn(n, if (n == note) velocity else velocity * 0.86f, eventTimeNanos)
        }
        onStrike()
    }

    override fun noteOff(note: Int) {
        val notes = playing[note] ?: return
        playing[note] = null
        for (n in notes) if (--holders[n] == 0) out.noteOff(n)
    }
}
