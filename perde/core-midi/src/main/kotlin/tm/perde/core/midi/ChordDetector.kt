package tm.perde.core.midi

/** [bass] is a pitch class when the chord is inverted, otherwise null. */
data class Chord(val root: Int, val suffix: String, val bass: Int?) {
    fun name(naming: NoteNaming): String {
        val names = if (naming == NoteNaming.Off) NoteNaming.Letters else naming
        // "Domaj7" is hard to read; syllables get a little room before the suffix.
        val space = if (names == NoteNaming.Solfege && suffix.isNotEmpty()) "\u2009" else ""
        return pitchName(root, names) + space + suffix + (bass?.let { "/" + pitchName(it, names) } ?: "")
    }
}

/** Names the chord in a set of sounding notes. */
object ChordDetector {
    private class Shape(val suffix: String, vararg intervals: Int) {
        val mask = intervals.fold(0) { m, i -> m or (1 shl i) }
    }

    // More common readings come first and win when two shapes fit equally well.
    private val shapes = listOf(
        Shape("", 0, 4, 7), Shape("m", 0, 3, 7), Shape("7", 0, 4, 7, 10), Shape("maj7", 0, 4, 7, 11),
        Shape("m7", 0, 3, 7, 10), Shape("sus4", 0, 5, 7), Shape("sus2", 0, 2, 7),
        Shape("dim", 0, 3, 6), Shape("aug", 0, 4, 8), Shape("6", 0, 4, 7, 9), Shape("m6", 0, 3, 7, 9),
        Shape("dim7", 0, 3, 6, 9), Shape("m7♭5", 0, 3, 6, 10), Shape("m(maj7)", 0, 3, 7, 11),
        Shape("add9", 0, 2, 4, 7), Shape("m(add9)", 0, 2, 3, 7), Shape("9", 0, 2, 4, 7, 10),
        Shape("maj9", 0, 2, 4, 7, 11), Shape("m9", 0, 2, 3, 7, 10), Shape("7sus4", 0, 5, 7, 10),
        Shape("7♭9", 0, 1, 4, 7, 10), Shape("7♯5", 0, 4, 8, 10),
        // The fifth is the note players leave out most.
        Shape("7", 0, 4, 10), Shape("maj7", 0, 4, 11), Shape("m7", 0, 3, 10), Shape("9", 0, 2, 4, 10),
        Shape("5", 0, 7),
    )

    /** [low] holds notes 0..63 and [high] notes 64..127 as bits. Null if it is no known chord. */
    fun detect(low: Long, high: Long): Chord? {
        var classes = 0
        var bass = -1
        for (note in PianoRange.FIRST..PianoRange.LAST) {
            val word = if (note < 64) low else high
            if ((word shr (note and 63)) and 1L == 0L) continue
            if (bass < 0) bass = note % 12
            classes = classes or (1 shl (note % 12))
        }
        if (Integer.bitCount(classes) < 2) return null
        // Try the bass note as the root first: C6 and Am7 are the same keys otherwise.
        for (step in 0 until 12) {
            val root = (bass + step) % 12
            if (classes shr root and 1 == 0) continue
            val turned = ((classes shr root) or (classes shl (12 - root))) and 0xFFF
            val shape = shapes.firstOrNull { it.mask == turned } ?: continue
            // Two notes make a power chord only when the root is at the bottom.
            if (shape.suffix == "5" && step != 0) continue
            // "Cadd9/G"-like exotic inversions are more confusing than helpful.
            return Chord(root, shape.suffix, if (step == 0) null else bass)
        }
        return null
    }

    fun detect(notes: Collection<Int>): Chord? {
        var low = 0L
        var high = 0L
        for (n in notes) if (n < 64) low = low or (1L shl n) else high = high or (1L shl (n - 64))
        return detect(low, high)
    }
}
