package tm.perde.feature.piano.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.isBlackKey

class KeyboardGeometryTest {
    /** All 88 keys, each white key 100 px wide and 1000 px long. */
    private val full = KeyboardGeometry(5200f, 1000f, firstWhite = 0f, visibleWhites = 52f)

    @Test
    fun `the middle of every key hits that key`() {
        for (note in PianoRange.FIRST..PianoRange.LAST) {
            val x = full.left(note) + full.widthOf(note) / 2
            val y = if (isBlackKey(note)) full.blackHeight / 2 else full.blackHeight + 50f
            assertEquals(note, full.noteAt(x, y))
        }
    }

    @Test
    fun `whites are reachable between the blacks and in front of them`() {
        val d = 62
        val center = full.left(d) + full.whiteWidth / 2
        assertEquals(d, full.noteAt(center, 10f))
        val underCSharp = full.left(61) + full.blackWidth / 2 + 12f
        assertEquals(61, full.noteAt(underCSharp, full.blackHeight - 1f))
        assertEquals(d, full.noteAt(underCSharp, full.blackHeight + 1f))
    }

    @Test
    fun `the keyboard spans A0 to C8 without gaps`() {
        var previous = PianoRange.FIRST
        var x = 0.5f
        while (x < full.width) {
            val note = full.noteAt(x, 990f)
            assertTrue("gap at $x", note == previous || KeyboardGeometry.whiteIndexOf(note) ==
                KeyboardGeometry.whiteIndexOf(previous) + 1)
            previous = note
            x += 1f
        }
        assertEquals(PianoRange.LAST, previous)
    }

    @Test
    fun `points outside hit nothing`() {
        for ((x, y) in listOf(-1f to 5f, 5200f to 5f, 5f to -1f, 5f to 1000f)) {
            assertEquals(KeyboardGeometry.NO_KEY, full.noteAt(x, y))
        }
    }

    @Test
    fun `scrolling moves the visible range, also by fractions`() {
        val middleC = KeyboardGeometry.whiteIndexOf(60).toFloat()
        val scrolled = KeyboardGeometry(1400f, 500f, firstWhite = middleC, visibleWhites = 14f)
        assertEquals(60, scrolled.noteAt(1f, 499f))
        assertEquals(83, scrolled.noteAt(1399f, 499f))
        assertFalse(scrolled.isVisible(59))
        assertTrue(scrolled.isVisible(83))

        val half = KeyboardGeometry(1400f, 500f, firstWhite = middleC + 0.5f, visibleWhites = 14f)
        assertEquals(60, half.noteAt(49f, 499f))
        assertEquals(62, half.noteAt(51f, 499f))
    }

    @Test
    fun `depth is measured along the key that was hit`() {
        assertEquals(0.5f, full.depthOf(60, 500f), 1e-4f)
        assertEquals(1f, full.depthOf(61, full.blackHeight), 1e-4f)
    }
}
