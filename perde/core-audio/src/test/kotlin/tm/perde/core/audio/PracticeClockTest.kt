package tm.perde.core.audio

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeClockTest {
    private val saved = ArrayList<Long>()
    private val clock = PracticeClock { saved += it }

    private fun play(second: Double) = clock.onNoteOn(60, 0.5f, 1_000_000_000L + (second * 1e9).toLong())

    @Test
    fun `playing counts and breaks do not`() {
        for (i in 0..10) play(i * 0.5) // five seconds
        play(605.0) // ten minutes of tea
        for (i in 0..6) play(605.0 + i) // six more seconds
        clock.flush()
        assertEquals(11L, saved.sum())
        clock.flush()
        assertEquals(1, saved.size)
    }

    @Test
    fun `long sessions are saved on the way`() {
        for (i in 0..60) play(i.toDouble())
        assertEquals(3, saved.size)
        clock.flush()
        assertEquals(60L, saved.sum())
    }

    @Test
    fun `a day begins at midnight where the player is`() {
        val ashgabat = TimeZone.getTimeZone("GMT+5")
        val evening = 1_798_050_600_000L // 23 December 2026, 18:30 UTC
        assertEquals(PracticeDiary.today(evening, TimeZone.getTimeZone("UTC")), PracticeDiary.today(evening, ashgabat))
        assertEquals(
            PracticeDiary.today(evening, ashgabat) + 1,
            PracticeDiary.today(evening + 3_600_000, ashgabat),
        )
        val calendar = Calendar.getInstance(ashgabat).apply { timeInMillis = evening }
        assertEquals(calendar[Calendar.DAY_OF_WEEK], PracticeDiary.toCalendarDay(PracticeDiary.today(evening, ashgabat)))
    }

    @Test
    fun `bars are as long as their beats`() {
        assertEquals(2_000_000_000L, Groove.Pop.barNanos(120, 3))
        assertEquals(1_500_000_000L, Groove.Click.barNanos(120, 3))
        assertEquals(2_250_000_000L, Groove.NineEight.barNanos(120, 4))
    }
}
