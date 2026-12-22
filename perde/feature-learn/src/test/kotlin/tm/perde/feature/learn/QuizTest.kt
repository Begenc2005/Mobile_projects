package tm.perde.feature.learn

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey
import tm.perde.feature.learn.practice.ChordKind
import tm.perde.feature.learn.practice.Exercise
import tm.perde.feature.learn.practice.PracticeSummary
import tm.perde.feature.learn.practice.Quiz
import tm.perde.feature.learn.practice.Written

class QuizTest {
    @Test
    fun `every question can be answered and is heard as asked`() {
        for (exercise in Exercise.entries - Exercise.Echo) for (level in 1..3) for (seed in 0..40) {
            val quiz = Quiz(exercise, level, Random(seed))
            var rounds = 0
            while (!quiz.finished) {
                val q = quiz.question
                for (note in q.sound.flatten()) assertTrue(note in PianoRange.FIRST..PianoRange.LAST)
                when (exercise) {
                    Exercise.Intervals -> {
                        val notes = q.sound.flatten()
                        assertEquals(q.answer, notes.max() - notes.min())
                        assertTrue(q.answer in q.options)
                    }
                    Exercise.Chords -> {
                        val chord = q.sound.first()
                        assertEquals(ChordKind.entries[q.answer].above, chord.map { it - chord.first() })
                        assertTrue(q.answer in q.options)
                    }
                    Exercise.Reading -> assertEquals(q.answer, q.written)
                    else -> assertEquals(q.answer, q.sound.last().single())
                }
                if (exercise.onKeys) assertTrue(q.answer in quiz.keys)
                assertEquals(Quiz.Verdict.Right, quiz.answer(q.answer))
                quiz.advance()
                rounds++
            }
            assertEquals(Quiz.ROUNDS, rounds)
            assertEquals(3, quiz.stars)
        }
    }

    @Test
    fun `wrong answers cost stars`() {
        val quiz = Quiz(Exercise.Chords, 1, Random(1))
        for (i in 0 until Quiz.ROUNDS) {
            val answer = quiz.question.answer
            val given = if (i < 3) quiz.question.options.first { it != answer } else answer
            assertEquals(if (i < 3) Quiz.Verdict.Wrong else Quiz.Verdict.Right, quiz.answer(given))
            quiz.advance()
        }
        assertEquals(7, quiz.score)
        assertEquals(1, quiz.stars)
    }

    @Test
    fun `the melody grows until a wrong note ends it`() {
        val quiz = Quiz(Exercise.Echo, 2, Random(3))
        for (length in 1..7) {
            val melody = quiz.question.sound.map { it.single() }
            assertEquals(length, melody.size)
            for ((i, note) in melody.withIndex()) {
                assertEquals(if (i == length - 1) Quiz.Verdict.Right else Quiz.Verdict.GoOn, quiz.answer(note))
            }
            quiz.advance()
            assertEquals(melody, quiz.question.sound.map { it.single() }.take(length))
        }
        assertEquals(Quiz.Verdict.Wrong, quiz.answer(quiz.question.sound.first().single() + 1))
        assertTrue(quiz.finished)
        assertEquals(7, quiz.score)
        assertEquals(2, quiz.stars)
    }

    @Test
    fun `notes are written on the right line`() {
        assertEquals(Written(true, 0, false), Written.of(71)) // B4, middle line
        assertEquals(Written(true, -4, false), Written.of(64)) // E4, lowest line
        assertEquals(Written(true, 4, false), Written.of(77)) // F5, highest line
        assertEquals(listOf(-6), Written.of(60).ledgers) // middle C hangs below
        assertEquals(listOf(6), Written.of(81).ledgers) // A5 above
        assertEquals(Written(false, 0, false), Written.of(50)) // D3, middle line of the bass
        assertEquals(Written(false, -4, false), Written.of(43)) // G2, lowest line
        assertEquals(Written(true, -5, true), Written.of(63)) // D♯4
        assertTrue(Written.of(64).ledgers.isEmpty())
        for (level in 1..3) for (key in Quiz(Exercise.Reading, level).keys) {
            assertEquals(isBlackKey(key), Written.of(key).sharp)
            assertTrue(Written.of(key).ledgers.size <= 1)
        }
    }

    @Test
    fun `the diary counts days in a row`() {
        val days = mapOf(100L to 600L, 99L to 61L, 98L to 3000L, 96L to 900L)
        val summary = PracticeSummary.of(days, 100)
        assertEquals(3, summary.streak)
        assertEquals(600L, summary.todaySeconds)
        assertEquals(listOf(15, 0, 50, 1, 10), summary.minutes.takeLast(5))
        assertEquals("not lost before the day is over", 3, PracticeSummary.of(days, 101).streak)
        assertEquals(0, PracticeSummary.of(days, 102).streak)
        assertEquals("a few notes are not practice", 0, PracticeSummary.of(mapOf(5L to 12L), 5).streak)
        assertFalse(PracticeSummary.of(emptyMap(), 7).minutes.any { it != 0 })
    }
}
