package tm.perde.core.midi

enum class Hand { Left, Right }

/** Times are microseconds from the start of the song. */
data class SongNote(
    val note: Int,
    val start: Long,
    val duration: Long,
    val velocity: Float,
    val hand: Hand,
) {
    val end: Long get() = start + duration
}

data class PedalChange(val time: Long, val down: Boolean)

/** Notes are sorted by start time, then pitch. [barLines] may be empty when nothing is known. */
data class Song(
    val title: String,
    val notes: List<SongNote>,
    val pedal: List<PedalChange> = emptyList(),
    val barLines: List<Long> = emptyList(),
) {
    val duration: Long = notes.maxOfOrNull { it.end } ?: 0

    fun hasHand(hand: Hand): Boolean = notes.any { it.hand == hand }

    companion object {
        val noteOrder: Comparator<SongNote> = compareBy({ it.start }, { it.note })
    }
}
