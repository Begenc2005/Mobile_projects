package tm.perde.core.midi

/**
 * The same piece for smaller hands: the tune with one finger at a time in the right hand, single
 * bass notes in the left, and only as many of both as can be followed at first sight.
 */
fun Song.easy(): Song {
    val melody = thin(
        clusters(notes.filter { it.hand == Hand.Right }).map { chord -> chord.maxBy { it.note } },
        MELODY_GAP,
    )
    val bass = thin(
        clusters(notes.filter { it.hand == Hand.Left }).map { chord -> chord.minBy { it.note } },
        BASS_GAP,
    )
    // Fewer notes have to carry the sound: each one lasts until the next, within reason.
    val simple = connect(melody, 1_600_000) + connect(bass, 2_400_000)
    val taken = melody.groupBy { it.note }
    return copy(
        notes = simple.filterNot { n ->
            n.hand == Hand.Left && taken[n.note].orEmpty().any { it.start < n.end && n.start < it.end }
        }.sortedWith(Song.noteOrder),
    )
}

/** Whether [easy] would make a real difference. */
fun Song.isDemanding(): Boolean = notes.size > 40 && easy().notes.size < notes.size * 3 / 4

private const val CHORD = 45_000L
private const val MELODY_GAP = 235_000L
private const val BASS_GAP = 560_000L

private fun clusters(notes: List<SongNote>): List<List<SongNote>> {
    val result = mutableListOf<MutableList<SongNote>>()
    for (n in notes) {
        val last = result.lastOrNull()
        if (last != null && n.start - last[0].start <= CHORD) last += n else result += mutableListOf(n)
    }
    return result
}

/** Leaves out what comes too soon; a grace note makes way for the note it leads to. */
private fun thin(notes: List<SongNote>, gap: Long): List<SongNote> {
    val kept = mutableListOf<SongNote>()
    for (n in notes) {
        val last = kept.lastOrNull()
        when {
            last == null || n.start - last.start >= gap -> kept += n
            last.duration < 110_000 && n.duration > 2 * last.duration -> kept[kept.lastIndex] = n
        }
    }
    return kept
}

private fun connect(notes: List<SongNote>, longest: Long) = notes.mapIndexed { i, n ->
    val next = notes.getOrNull(i + 1)?.start ?: n.end
    val room = next - n.start - 20_000
    n.copy(duration = maxOf(60_000L, minOf(room, maxOf(n.duration, minOf(room, longest)))))
}
