package tm.perde.feature.learn.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import tm.perde.core.midi.Hand
import tm.perde.core.midi.Song

enum class GameMode {
    /** The song waits at every note until the right key is pressed. */
    Learn,

    /** The song keeps going; timing is scored. */
    Play,

    /** The app plays, the player watches. */
    Watch,
}

enum class HandChoice(val hands: Set<Hand>) {
    Both(setOf(Hand.Left, Hand.Right)),
    Right(setOf(Hand.Right)),
    Left(setOf(Hand.Left)),
}

enum class Judgement(val points: Int, val weight: Float) {
    Perfect(100, 1f),
    Good(70, 0.75f),
    Early(40, 0.45f),
    Late(40, 0.45f),
    Miss(0, 0f),
}

data class GameResult(
    val score: Int,
    val accuracy: Int,
    val stars: Int,
    val bestCombo: Int,
    val perfect: Int,
    val good: Int,
    val rough: Int,
    val missed: Int,
    val wrong: Int,
)

/**
 * The rules of the game, without clock, sound or screen.
 *
 * All times are song time in microseconds. Timing windows are in real time, so they are scaled by
 * [speed]: at half speed the same slip of the finger covers half as much of the song.
 */
class GameSession(
    val song: Song,
    val mode: GameMode,
    choice: HandChoice,
    val speed: Float = 1f,
) {
    /** Falls back to every hand the song has, so that a one-handed song is always playable. */
    val hands: Set<Hand> = choice.hands.filter(song::hasHand).toSet()
        .ifEmpty { Hand.entries.filter(song::hasHand).toSet() }

    private val states = ByteArray(song.notes.size)

    /** The first note that has not been decided yet; everything before it is history. */
    private var cursor = 0

    var score = 0
        private set
    var combo = 0
        private set
    private var bestCombo = 0
    private val counts = IntArray(Judgement.entries.size)
    private var wrong = 0

    fun isPractised(hand: Hand): Boolean = mode != GameMode.Watch && hand in hands

    private fun isTarget(index: Int) = isPractised(song.notes[index].hand)

    fun status(index: Int): Int = states[index].toInt()

    private fun window(millis: Int): Long = (millis * 1000L * speed).toLong()

    /** 1..4, going up with every ten notes in a row. */
    val multiplier: Int get() = min(4, 1 + combo / 10)

    /** In learning mode song time must not pass this point; null means it can run freely. */
    fun gate(): Long? {
        if (mode != GameMode.Learn) return null
        advanceCursor()
        for (i in cursor until song.notes.size) {
            if (states[i] == WAITING && isTarget(i)) return song.notes[i].start
        }
        return null
    }

    /** Calls [each] for the keys to press at the gate. */
    fun wanted(each: (note: Int, hand: Hand) -> Unit) {
        val gate = gate() ?: return
        var i = cursor
        while (i < song.notes.size && song.notes[i].start <= gate + CHORD) {
            if (states[i] == WAITING && isTarget(i)) each(song.notes[i].note, song.notes[i].hand)
            i++
        }
    }

    /** The player pressed a key. Returns null when it belongs to no note that is due. */
    fun press(note: Int, time: Long): Judgement? {
        if (mode == GameMode.Watch) return null
        advanceCursor()
        val reach = window(if (mode == GameMode.Learn) LEARN_EARLY_MS else ROUGH_MS)
        var found = -1
        var i = cursor
        while (i < song.notes.size) {
            val n = song.notes[i]
            if (n.start - time > reach) break
            if (states[i] == WAITING && n.note == note && isTarget(i)) {
                if (mode == GameMode.Learn || abs(n.start - time) <= reach) {
                    // The oldest candidate wins, unless a later one is clearly closer in time.
                    if (found < 0 || abs(n.start - time) < abs(song.notes[found].start - time) / 2) found = i
                }
            }
            i++
        }
        if (found < 0) {
            wrong++
            if (mode == GameMode.Learn) combo = 0
            return null
        }
        val off = time - song.notes[found].start
        val judgement = when {
            mode == GameMode.Learn -> Judgement.Perfect
            abs(off) <= window(PERFECT_MS) -> Judgement.Perfect
            abs(off) <= window(GOOD_MS) -> Judgement.Good
            off < 0 -> Judgement.Early
            else -> Judgement.Late
        }
        states[found] = PLAYED
        counts[judgement.ordinal]++
        score += judgement.points * multiplier
        combo++
        bestCombo = max(bestCombo, combo)
        return judgement
    }

    /** Marks notes that can no longer be hit and calls [onMiss] for each of them. */
    fun advance(time: Long, onMiss: (note: Int) -> Unit = {}) {
        if (mode != GameMode.Play) return
        advanceCursor()
        val limit = time - window(ROUGH_MS)
        var i = cursor
        while (i < song.notes.size && song.notes[i].start < limit) {
            if (states[i] == WAITING && isTarget(i)) {
                states[i] = MISSED
                counts[Judgement.Miss.ordinal]++
                combo = 0
                onMiss(song.notes[i].note)
            }
            i++
        }
    }

    private fun advanceCursor() {
        while (cursor < song.notes.size && (states[cursor] != WAITING || !isTarget(cursor))) cursor++
    }

    /** Starts over from [time]: notes from there on are waiting again. The score stays. */
    fun rewind(time: Long) {
        for (i in song.notes.indices) if (song.notes[i].start >= time) states[i] = WAITING
        cursor = 0
        combo = 0
    }

    /** Leaves out everything before [time], as after a jump forward. */
    fun skipTo(time: Long) {
        for (i in song.notes.indices) {
            if (song.notes[i].start < time && states[i] == WAITING) states[i] = SKIPPED
        }
        rewind(time)
    }

    fun result(): GameResult {
        val decided = counts.sum()
        val weight = Judgement.entries.sumOf { (counts[it.ordinal] * it.weight).toDouble() }
        // Wrong keys count against a careful, unhurried run through the song only.
        val total = decided + if (mode == GameMode.Learn) wrong else 0
        val accuracy = if (total == 0) 0f else (weight / total).toFloat()
        return GameResult(
            score = score,
            accuracy = (accuracy * 100).roundToInt(),
            stars = when {
                accuracy >= 0.9f -> 3
                accuracy >= 0.7f -> 2
                accuracy >= 0.45f -> 1
                else -> 0
            },
            bestCombo = bestCombo,
            perfect = counts[Judgement.Perfect.ordinal],
            good = counts[Judgement.Good.ordinal],
            rough = counts[Judgement.Early.ordinal] + counts[Judgement.Late.ordinal],
            missed = counts[Judgement.Miss.ordinal],
            wrong = wrong,
        )
    }

    companion object {
        const val PERFECT_MS = 65
        const val GOOD_MS = 125
        const val ROUGH_MS = 210
        const val LEARN_EARLY_MS = 280

        /** Notes this close together are one chord. */
        const val CHORD = 30_000L

        private const val WAITING: Byte = 0
        private const val PLAYED: Byte = 1
        private const val MISSED: Byte = 2
        private const val SKIPPED: Byte = 3
    }
}
