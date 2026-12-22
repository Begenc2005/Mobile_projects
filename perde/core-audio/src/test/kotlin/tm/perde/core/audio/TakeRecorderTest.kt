package tm.perde.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.PedalChange

class TakeRecorderTest {
    private val take = TakeRecorder()
    private fun ms(v: Long) = v * 1_000_000 + 77_000_000_000

    @Test
    fun `time starts with the first note and open notes are closed at the end`() {
        take.onPedal(true, ms(0))
        take.onNoteOn(60, 0.5f, ms(4000))
        take.onNoteOn(48, 0.9f, ms(4250))
        take.onNoteOff(60, ms(4500))
        take.onPedal(false, ms(4600))
        val song = take.finish("a", ms(5000))
        assertEquals(listOf(60, 48), song.notes.map { it.note })
        assertEquals(listOf(0L, 250_000L), song.notes.map { it.start })
        assertEquals(listOf(500_000L, 750_000L), song.notes.map { it.duration })
        assertEquals(listOf(PedalChange(0, true), PedalChange(600_000, false)), song.pedal)
    }

    @Test
    fun `striking a held key again makes two notes`() {
        take.onNoteOn(60, 0.5f, ms(0))
        take.onNoteOn(60, 0.6f, ms(300))
        take.onNoteOff(60, ms(600))
        val song = take.finish("a", ms(700))
        assertEquals(listOf(300_000L, 300_000L), song.notes.map { it.duration })
    }

    @Test
    fun `nothing played means nothing to save`() {
        take.onPedal(true, ms(0))
        take.onNoteOff(60, ms(5))
        assertTrue(take.isEmpty)
        assertTrue(take.finish("a", ms(10)).notes.isEmpty())
    }
}
