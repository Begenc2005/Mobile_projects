package tm.perde.feature.learn.practice

import kotlin.random.Random
import tm.perde.core.midi.isBlackKey

/** Exercises for ear, eye and memory. */
enum class Exercise {
    /** Repeat a melody that grows by one note every time. */
    Echo,

    /** Press the key of a written note. */
    Reading,

    /** Find the key of a note by ear. */
    FindNote,

    /** Tell how far apart two notes are. */
    Intervals,

    /** Tell the kind of a chord. */
    Chords;

    /** Whether the answer is a key rather than one of a few names. */
    val onKeys: Boolean get() = this == Echo || this == Reading || this == FindNote

    /** Under which the best result is kept, next to those of the songs. */
    fun scoreId(level: Int) = "exercise:$name:$level"
}

enum class ChordKind(vararg above: Int) {
    Major(0, 4, 7),
    Minor(0, 3, 7),
    Diminished(0, 3, 6),
    Augmented(0, 4, 8),
    Seventh(0, 4, 7, 10),
    MajorSeventh(0, 4, 7, 11),
    MinorSeventh(0, 3, 7, 10),
    Fourth(0, 5, 7);

    val above: List<Int> = above.toList()
}

/**
 * One question. [sound] is a series of strikes, each of one or more notes at once. [answer] is a
 * note, a number of semitones or the ordinal of a [ChordKind]; [options] are what to choose from.
 */
data class Question(
    val sound: List<List<Int>>,
    val answer: Int,
    val options: List<Int> = emptyList(),
    /** Written instead of played. */
    val written: Int? = null,
)

/** Rules of the exercises, without clock, sound or screen. [level] is 1..3. */
class Quiz(val exercise: Exercise, val level: Int, private val random: Random = Random.Default) {
    /** Keys that may be asked for, and that the screen has to show. */
    val keys: List<Int> = when (exercise) {
        Exercise.Echo -> when (level) {
            1 -> listOf(60, 62, 64, 65, 67)
            2 -> whites(60, 72)
            else -> (60..72).toList()
        }
        Exercise.FindNote -> when (level) {
            1 -> whites(60, 67)
            2 -> whites(60, 72)
            else -> (60..72).toList()
        }
        Exercise.Reading -> when (level) {
            1 -> whites(60, 72)
            2 -> whites(41, 79)
            else -> (41..81).toList()
        }
        else -> (48..76).toList()
    }

    var round = 0
        private set
    var correct = 0
        private set
    var question = next(null)
        private set

    /** Notes of the melody so far, for [Exercise.Echo]. */
    private val melody get() = question.sound.map { it.single() }

    /** Next note of the melody that the player owes. */
    var position = 0
        private set

    val finished: Boolean get() = if (exercise == Exercise.Echo) lost || melody.size > LONGEST else round >= ROUNDS
    private var lost = false

    /** Right answers for the quizzes; the longest melody for [Exercise.Echo]. */
    val score: Int get() = correct

    val stars: Int
        get() {
            val steps = if (exercise == Exercise.Echo) listOf(4, 7, 10) else listOf(6, 8, 10)
            return steps.count { correct >= it }
        }

    enum class Verdict { Right, Wrong, GoOn }

    /** Judges an answer. A melody is answered note by note. */
    fun answer(value: Int): Verdict {
        if (exercise == Exercise.Echo) {
            if (value != melody[position]) {
                lost = true
                return Verdict.Wrong
            }
            if (++position < melody.size) return Verdict.GoOn
            correct = melody.size
            return Verdict.Right
        }
        val right = value == question.answer
        if (right) correct++
        return if (right) Verdict.Right else Verdict.Wrong
    }

    fun advance() {
        round++
        position = 0
        if (!finished) question = next(question)
    }

    private fun next(last: Question?): Question = when (exercise) {
        Exercise.Echo -> {
            val before = last?.sound.orEmpty()
            // Three times the same note in a row is hard to count and no fun.
            val again = before.takeLast(2).takeIf { it.size == 2 && it[0] == it[1] }?.first()?.single()
            val note = keys.filter { it != again }.random(random)
            Question(before + listOf(listOf(note)), note)
        }
        Exercise.Reading -> fresh(last) {
            val note = keys.random(random)
            Question(emptyList(), note, written = note)
        }
        Exercise.FindNote -> fresh(last) {
            // Middle C comes first: without it only perfect pitch would help.
            val note = keys.random(random)
            Question(listOf(listOf(60), listOf(note)), note)
        }
        Exercise.Intervals -> fresh(last) {
            val options = when (level) {
                1 -> listOf(2, 4, 7, 12)
                2 -> listOf(2, 3, 4, 5, 7, 9, 12)
                else -> (1..12).toList()
            }
            val distance = options.random(random)
            val low = random.nextInt(52, 77 - distance)
            val pair = listOf(listOf(low), listOf(low + distance))
            val sound = when (if (level == 1) 0 else random.nextInt(level + 1)) {
                0, 1 -> pair
                2 -> pair.reversed()
                else -> listOf(listOf(low, low + distance))
            }
            Question(sound, distance, options)
        }
        Exercise.Chords -> fresh(last) {
            val options = when (level) {
                1 -> listOf(ChordKind.Major, ChordKind.Minor)
                2 -> listOf(ChordKind.Major, ChordKind.Minor, ChordKind.Diminished, ChordKind.Augmented)
                else -> ChordKind.entries
            }
            val kind = options.random(random)
            val root = random.nextInt(52, 65)
            val notes = kind.above.map { root + it }
            Question(listOf(notes) + if (level == 1) emptyList() else notes.map { listOf(it) }, kind.ordinal, options.map { it.ordinal })
        }
    }

    /** The same thing twice in a row looks like a mistake. */
    private fun fresh(last: Question?, make: () -> Question): Question {
        var q = make()
        var tries = 0
        while (last != null && q.sound == last.sound && q.answer == last.answer && tries++ < 20) q = make()
        return q
    }

    companion object {
        const val ROUNDS = 10
        const val LONGEST = 30
        private fun whites(from: Int, to: Int) = (from..to).filterNot(::isBlackKey)
    }
}

/** Where a note is written: on which staff and how many steps above its middle line. */
data class Written(val treble: Boolean, val step: Int, val sharp: Boolean) {
    /** Lines beyond the five, as steps; empty for notes on the staff. */
    val ledgers: List<Int>
        get() = when {
            step >= 6 -> (6..step step 2).toList()
            step <= -6 -> (-6 downTo step step 2).toList()
            else -> emptyList()
        }

    companion object {
        private val letters = intArrayOf(0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6)

        /** Counts white keys from C of octave -1. */
        private fun diatonic(note: Int) = note / 12 * 7 + letters[note % 12]

        fun of(note: Int): Written {
            val treble = note >= 60
            // The middle line is B4 with a treble clef and D3 with a bass clef.
            return Written(treble, diatonic(note) - diatonic(if (treble) 71 else 50), isBlackKey(note))
        }
    }
}

/** What the diary says about the last days. */
data class PracticeSummary(
    val todaySeconds: Long = 0,
    /** Days in a row with some playing, today included once something has been played. */
    val streak: Int = 0,
    /** Minutes of the last [DAYS] days, today last. */
    val minutes: List<Int> = List(DAYS) { 0 },
    val totalSeconds: Long = 0,
) {
    companion object {
        const val DAYS = 14

        /** A day counts for the streak from one minute on. */
        private const val ENOUGH = 60

        fun of(days: Map<Long, Long>, today: Long): PracticeSummary {
            fun played(day: Long) = (days[day] ?: 0) >= ENOUGH
            // Until midnight the streak of yesterday is not lost.
            var day = if (played(today)) today else today - 1
            var streak = 0
            while (played(day)) {
                streak++
                day--
            }
            return PracticeSummary(
                days[today] ?: 0,
                streak,
                (0 until DAYS).map { ((days[today - DAYS + 1 + it] ?: 0) / 60).toInt() },
                days.values.sum(),
            )
        }
    }
}
