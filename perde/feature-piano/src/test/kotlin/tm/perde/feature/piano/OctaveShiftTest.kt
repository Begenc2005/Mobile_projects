package tm.perde.feature.piano

import org.junit.Assert.assertEquals
import org.junit.Test
import tm.perde.feature.piano.keyboard.KeyboardGeometry

class OctaveShiftTest {
    private fun shift(from: Int, octaves: Int) =
        KeyboardGeometry.whiteNoteAt(nextFirstWhite(KeyboardGeometry.whiteIndexOf(from), octaves))

    @Test
    fun `from a C it moves exactly one octave`() {
        assertEquals(60, shift(48, 1))
        assertEquals(36, shift(48, -1))
    }

    @Test
    fun `from anywhere else it lands on the next C`() {
        assertEquals(60, shift(57, 1)) // A3 up to C4
        assertEquals(48, shift(57, -1)) // A3 down to C3
        assertEquals(24, shift(21, 1)) // the very first key up to C1
    }
}
