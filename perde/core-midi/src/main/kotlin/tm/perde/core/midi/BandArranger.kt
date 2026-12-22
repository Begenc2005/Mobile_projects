package tm.perde.core.midi

/**
 * Makes a piano piece out of a file that was written for a whole band: the lead goes to the right
 * hand, bass and harmony become a left hand that can really be played.
 *
 * Times are in ticks; [quarter] is the length of a quarter note.
 */
internal class BandArranger(private val quarter: Long) {
    class Part(val name: String, val program: Int, val notes: List<Note>)
    class Note(val note: Int, val start: Long, val end: Long, val velocity: Int)
    class Played(val note: Note, val hand: Hand)

    fun arrange(parts: List<Part>): List<Played> {
        val pitched = parts.filter { it.notes.isNotEmpty() && it.program < FIRST_NOISE }
            .ifEmpty { parts.filter { it.notes.isNotEmpty() } }
        val lead = pitched.maxBy(::leadScore)
        val others = pitched.filter { it !== lead }
        val right = rightHand(lead, others)
        val left = leftHand(others.ifEmpty { listOf(lead) }, right)
        return right.map { Played(it, Hand.Right) } + left.map { Played(it, Hand.Left) }
    }

    private fun leadScore(part: Part): Double {
        val onsets = part.notes.groupBy { it.start / (quarter / 8).coerceAtLeast(1) }
        val alone = onsets.values.count { it.size == 1 }.toDouble() / onsets.size
        val pitch = part.notes.sumOf { it.note }.toDouble() / part.notes.size
        var score = 1.6 * alone + ((pitch - 55) / 12).coerceIn(-1.0, 1.4) + minOf(1.0, onsets.size / 120.0)
        if (LEAD_NAMES.containsMatchIn(part.name)) score += 3.0
        if (BACKING_NAMES.containsMatchIn(part.name)) score -= 1.5
        if (part.program in BASSES) score -= 5.0
        if (part.program in PADS || part.program in ENSEMBLES) score -= 0.7
        return score
    }

    /** The lead's top line with one companion; where it rests, the next highest part takes over. */
    private fun rightHand(lead: Part, others: List<Part>): List<Note> {
        val average = lead.notes.sumOf { it.note } / lead.notes.size
        val lift = when {
            average < 52 -> 24
            average < 62 -> 12
            average > 88 -> -12
            else -> 0
        }
        val line = groups(lead.notes).flatMap { chord ->
            val top = chord.maxBy { it.note }
            val below = chord.filter { it.note < top.note && top.note - it.note in 3..12 }.maxByOrNull { it.note }
            listOfNotNull(top, below)
        }.map { it.moved(lift) }.sortedBy { it.start }

        val filler = others.filter { it.program !in BASSES }
            .maxByOrNull { part -> part.notes.sumOf { it.note }.toDouble() / part.notes.size }
            ?: return line
        val fill = groups(filler.notes).map { chord -> chord.maxBy { it.note } }
        val result = line.toMutableList()
        var soundingUntil = 0L
        var next = 0
        val rest = quarter * 4
        val starts = line.map { it.start } + Long.MAX_VALUE
        for (n in fill) {
            while (next < line.size && line[next].start <= n.start) {
                soundingUntil = maxOf(soundingUntil, line[next].end)
                next++
            }
            if (n.start >= soundingUntil + quarter / 2 && starts[next] - soundingUntil >= rest && n.end <= starts[next]) {
                result += if (n.note < 60) n.moved(12) else n
            }
        }
        return result.sortedBy { it.start }
    }

    /** Lowest note of every harmony plus up to two more, folded into the span of one hand. */
    private fun leftHand(parts: List<Part>, right: List<Note>): List<Note> {
        val result = mutableListOf<Note>()
        val chords = groups(parts.flatMap { it.notes }.sortedBy { it.start })
        var lastStart = Long.MIN_VALUE / 2
        var lastBass = -1
        for ((i, chord) in chords.withIndex()) {
            val start = chord[0].start
            var bass = chord.minOf { it.note }
            while (bass > 52) bass -= 12
            while (bass < 31) bass += 12
            val patience = if (bass % 12 == lastBass % 12) quarter * 3 / 4 else quarter * 3 / 8
            if (start - lastStart < patience) continue
            lastStart = start
            lastBass = bass
            val until = chords.getOrNull(i + 1)?.get(0)?.start ?: (start + quarter)
            val end = maxOf(until, chord.maxOf { it.end }.coerceAtMost(start + quarter * 2))
                .coerceAtLeast(start + quarter / 4)
            val lowestTune = right.lowestAround(start, end)
            val colours = chord.map { it.note % 12 }.distinct()
                .map { pitch -> bass + Math.floorMod(pitch - bass, 12) }
                .filter { it > bass + 2 && it < lowestTune }
                .sortedByDescending { it }.take(2)
            val velocity = chord.sumOf { it.velocity } / chord.size * 4 / 5
            for (pitch in listOf(bass) + colours) result += Note(pitch, start, end, velocity)
        }
        // One hand, one key: a repeated note ends before it starts again.
        val sounding = HashMap<Int, Int>()
        for (i in result.indices) {
            sounding[result[i].note]?.let { j ->
                if (result[j].end > result[i].start) {
                    result[j] = result[j].let { Note(it.note, it.start, maxOf(it.start + 1, result[i].start - 1), it.velocity) }
                }
            }
            sounding[result[i].note] = i
        }
        return result
    }

    private fun List<Note>.lowestAround(from: Long, to: Long): Int {
        var i = binarySearchBy(from - quarter * 2) { it.start }.let { if (it < 0) -it - 1 else it }
        var lowest = 128
        while (i < size && this[i].start < to) {
            if (this[i].end > from) lowest = minOf(lowest, this[i].note)
            i++
        }
        return lowest
    }

    private fun groups(notes: List<Note>): List<List<Note>> {
        val near = quarter / 10
        val result = mutableListOf<MutableList<Note>>()
        for (n in notes) {
            val last = result.lastOrNull()
            if (last != null && n.start - last[0].start <= near) last += n else result += mutableListOf(n)
        }
        return result
    }

    private fun Note.moved(by: Int) = Note((note + by).coerceIn(PianoRange.FIRST, PianoRange.LAST), start, end, velocity)

    private companion object {
        val LEAD_NAMES = Regex("melod|voca|voice|vox|lead|sing|solo|vokal|ses|şarkı", RegexOption.IGNORE_CASE)
        val BACKING_NAMES = Regex("bass|chord|akor|pad|rhythm|ritim|back|harmony|drum", RegexOption.IGNORE_CASE)
        val BASSES = 32..39
        val ENSEMBLES = 48..55
        val PADS = 88..103
        const val FIRST_NOISE = 112
    }
}
