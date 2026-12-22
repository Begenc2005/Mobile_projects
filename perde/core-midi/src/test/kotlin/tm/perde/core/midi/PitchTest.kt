package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Test

class PitchTest {
    private val keys = PianoRange.FIRST..PianoRange.LAST

    @Test
    fun `a piano has 88 keys of which 36 are black`() {
        assertEquals(PianoRange.KEY_COUNT, keys.count())
        assertEquals(36, keys.count(::isBlackKey))
        assertEquals(PianoRange.WHITE_COUNT, keys.count { !isBlackKey(it) })
    }

    @Test
    fun `black keys are the sharps`() {
        assertEquals(listOf(61, 63, 66, 68, 70), (60..71).filter(::isBlackKey))
    }

    @Test
    fun `octaves change at C`() {
        assertEquals(4, octaveOf(60))
        assertEquals(3, octaveOf(59))
        assertEquals(0, octaveOf(PianoRange.FIRST))
        assertEquals(8, octaveOf(PianoRange.LAST))
    }

    @Test
    fun `names follow the chosen system`() {
        assertEquals("Do", pitchName(60, NoteNaming.Solfege))
        assertEquals("Sol♯", pitchName(68, NoteNaming.Solfege))
        assertEquals("A", pitchName(69, NoteNaming.Letters))
        assertEquals("", pitchName(69, NoteNaming.Off))
    }
}
