package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SongTextTest {
    private fun song(body: String) = SongText.parse("title: T\nbpm: 60\ntime: 4/4\n$body").song

    @Test
    fun `lengths stick, dot and tie`() {
        val notes = song("R: C4/4 D4 E4/4. F4/8 | G4/2 ~G4/4 r |").notes
        assertEquals(listOf(60, 62, 64, 65, 67), notes.map { it.note })
        assertEquals(listOf(0L, 1_000_000L, 2_000_000L, 3_500_000L, 4_000_000L), notes.map { it.start })
        assertEquals(2_820_000L, notes.last().duration)
    }

    @Test
    fun `chords, accidentals and triplets`() {
        val notes = song("R: C#4+Eb4/1 |\nR: C4/8t D4 E4 r/2.. r/8 r/8t C4/8t |".substringBefore("\nR: C4/8t")).notes
        assertEquals(listOf(61, 63), notes.map { it.note })
        assertEquals(3, song("L: C3/8t D3 E3 r/4 r/2 |").notes.size)
    }

    @Test
    fun `a bar of the wrong length is an error`() {
        val error = assertThrows(IllegalArgumentException::class.java) { song("R: C4/4 D4 E4 | F4/1 |") }
        assertTrue(error.message!!.contains("bar 1"))
    }

    @Test
    fun `crossing hands leave the key to the melody`() {
        val notes = song("R: C4/1 |\nL: C4+E3/1 |").notes
        assertEquals(listOf(52 to Hand.Left, 60 to Hand.Right), notes.map { it.note to it.hand })
    }
}
