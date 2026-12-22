package tm.perde.core.midi

/**
 * The compact notation the built-in songs are written in.
 *
 * ```
 * title: Ode to Joy
 * bpm: 108
 * time: 4/4
 * pickup: 1/4
 * R: E4/4 E4 F4 G4 | G4 F4 E4 D4 |
 * L: C3+E3+G3/1 | G2+B2+D3/1 |
 * ```
 *
 * A note is a pitch with an optional length (`/4` quarter, `/4.` dotted, `/8t` triplet) that stays
 * in force until the next one. `+` joins a chord, `r` is a rest and a leading `~` ties a note to
 * the one before it. Lines with the same label continue each other; `R2` and `L2` are second
 * voices. Every bar is checked against the time signature, so a typing slip cannot go unnoticed.
 */
object SongText {
    class Entry(val fields: Map<String, String>, val song: Song)

    private const val WHOLE = 1920 // ticks; divisible by triplets and 32nds
    private val semitones = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

    fun parse(text: String): Entry {
        val fields = linkedMapOf<String, String>()
        val voices = linkedMapOf<String, StringBuilder>()
        for (line in text.lines()) {
            val label = line.substringBefore(':', "").trim()
            if (label.isEmpty() || line.startsWith("#")) continue
            val value = line.substringAfter(':').trim()
            if (label in setOf("R", "R2", "L", "L2")) {
                voices.getOrPut(label) { StringBuilder() }.append(value).append(' ')
            } else {
                fields[label] = value
            }
        }
        val title = fields.getValue("title")
        val barLength = fraction(fields["time"] ?: "4/4")
        val pickup = fields["pickup"]?.let(::fraction) ?: 0
        val microsPerTick = 60_000_000.0 / fields.getValue("bpm").toDouble() / (WHOLE / 4)
        fun micros(tick: Int) = Math.round(tick * microsPerTick)

        val notes = mutableListOf<SongNote>()
        var end = 0
        for ((label, body) in voices) {
            val hand = if (label[0] == 'R') Hand.Right else Hand.Left
            val velocity = when (label) {
                "R" -> 0.72f
                "L" -> 0.5f
                else -> 0.46f
            }
            val length = parseVoice("$title $label", body.toString(), barLength, pickup) { pitch, at, ticks ->
                // Strong beats a touch louder, and a sliver of air between repeated notes.
                val accent = if (Math.floorMod(at - pickup, barLength) == 0) 0.07f else 0f
                notes += SongNote(
                    pitch,
                    micros(at),
                    (micros(at + ticks) - micros(at)) * 94 / 100,
                    velocity + accent,
                    hand,
                )
            }
            end = maxOf(end, length)
        }
        val bars = generateSequence(pickup) { it + barLength }.takeWhile { it <= end }.map(::micros)
        // One pedal change per bar unless the piece asks for a dry sound.
        val pedal = if (fields["pedal"] == "bar") {
            bars.toList().dropLast(1)
                .flatMap { listOf(PedalChange(it, false), PedalChange(it + 60_000, true)) } +
                PedalChange(micros(end) + 1_500_000, false)
        } else {
            emptyList()
        }
        // A key can only be held by one hand: where the parts cross, the melody keeps it.
        val melody = notes.filter { it.hand == Hand.Right }.groupBy { it.note }
        val playable = notes.filterNot { n ->
            n.hand == Hand.Left && melody[n.note].orEmpty().any { it.start < n.end && n.start < it.end }
        }
        return Entry(fields, Song(title, playable.sortedWith(Song.noteOrder), pedal, bars.toList()))
    }

    private fun parseVoice(
        name: String,
        body: String,
        barLength: Int,
        pickup: Int,
        emit: (pitch: Int, at: Int, ticks: Int) -> Unit,
    ): Int {
        var length = WHOLE / 4
        var at = 0
        var bar = 0
        var pending = emptyList<Int>()
        var pendingAt = 0
        var pendingLength = 0
        fun flush() {
            for (pitch in pending) emit(pitch, pendingAt, pendingLength)
            pending = emptyList()
        }
        for (token in body.split(' ', '\t').filter { it.isNotEmpty() }) {
            if (token == "|") {
                bar++
                val expected = if (pickup > 0) pickup + (bar - 1) * barLength else bar * barLength
                require(at == expected) { "$name: bar $bar ends at $at instead of $expected" }
                continue
            }
            if ('/' in token) length = duration(name, token.substringAfter('/'))
            val what = token.substringBefore('/')
            when {
                what == "r" -> flush()
                what.startsWith("~") -> {
                    require(pending == pitches(name, what.drop(1))) { "$name: tie to another note in bar ${bar + 1}" }
                    pendingLength += length
                }
                else -> {
                    flush()
                    pending = pitches(name, what)
                    pendingAt = at
                    pendingLength = length
                }
            }
            at += length
        }
        flush()
        return at
    }

    private fun duration(name: String, text: String): Int {
        val base = text.trimEnd('.', 't').toIntOrNull()
        require(base != null && WHOLE % base == 0) { "$name: bad length $text" }
        val ticks = WHOLE / base
        return when {
            text.endsWith("..") -> ticks * 7 / 4
            text.endsWith('.') -> ticks * 3 / 2
            text.endsWith('t') -> ticks * 2 / 3
            else -> ticks
        }
    }

    private fun pitches(name: String, text: String): List<Int> = text.split('+').map { p ->
        val step = requireNotNull(semitones[p.firstOrNull()]) { "$name: bad note $p" }
        val shift = p.count { it == '#' } - p.count { it == 'b' }
        val octave = requireNotNull(p.trimStart(p[0], '#', 'b').toIntOrNull()) { "$name: bad note $p" }
        (12 * (octave + 1) + step + shift).also {
            require(it in PianoRange.FIRST..PianoRange.LAST) { "$name: $p is not on the piano" }
        }
    }

    private fun fraction(text: String): Int {
        val (a, b) = text.split('/').map(String::toInt)
        return WHOLE * a / b
    }
}
