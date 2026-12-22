package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChordDetectorTest {
    private fun name(vararg notes: Int) = ChordDetector.detect(notes.toList())?.name(NoteNaming.Letters)

    @Test
    fun `common chords`() {
        assertEquals("C", name(60, 64, 67))
        assertEquals("Am", name(57, 60, 64))
        assertEquals("G7", name(55, 59, 62, 65))
        assertEquals("Fmaj7", name(53, 57, 60, 64))
        assertEquals("Dm7", name(50, 53, 57, 60))
        assertEquals("Bdim", name(59, 62, 65))
        assertEquals("Esus4", name(52, 57, 59))
        assertEquals("C9", name(48, 52, 58, 62))
    }

    @Test
    fun `spread and doubled notes do not matter`() = assertEquals("C", name(36, 48, 67, 76, 84))

    @Test
    fun `inversions name the bass`() {
        assertEquals("C/E", name(52, 55, 60))
        assertEquals("G/B", name(47, 55, 62))
    }

    @Test
    fun `the bass decides between C6 and Am7`() {
        assertEquals("C6", name(48, 52, 55, 57))
        assertEquals("Am7", name(45, 48, 52, 55))
    }

    @Test
    fun `every major and minor triad in every inversion`() {
        for (root in 0..11) for (third in 3..4) {
            val pcs = listOf(0, third, 7).map { 48 + root + it }
            for (inversion in 0..2) {
                val keys = pcs.mapIndexed { i, n -> if (i < inversion) n + 12 else n }
                val chord = ChordDetector.detect(keys)!!
                assertEquals(root, chord.root)
                assertEquals(if (third == 3) "m" else "", chord.suffix)
                assertEquals(if (inversion == 0) null else pcs[inversion] % 12, chord.bass)
            }
        }
    }

    @Test
    fun `single notes, seconds and clusters are not chords`() {
        assertNull(name(60))
        assertNull(name(60, 72))
        assertNull(name(60, 61))
        assertNull(name(60, 61, 62, 63))
        assertNull(name())
    }

    @Test
    fun `names follow the naming system`() =
        assertEquals("La♯\u2009m", ChordDetector.detect(listOf(58, 61, 65))!!.name(NoteNaming.Solfege))
}
