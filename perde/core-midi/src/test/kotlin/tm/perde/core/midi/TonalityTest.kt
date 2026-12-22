package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TonalityTest {
    private val sounding = ArrayList<Int>()
    private val struck = ArrayList<Int>()
    private val keys = HelpedKeys(object : NoteSink {
        override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
            assertFalse("$note is struck twice without a release", note in sounding)
            sounding += note
            struck += note
        }

        override fun noteOff(note: Int) {
            assertTrue("$note was not sounding", sounding.remove(note))
        }
    })

    private fun on(note: Int) = keys.noteOn(note, 0.7f, 0)

    @Test
    fun `scales hold the right keys`() {
        val gMajor = Tonality(7, Scale.Major)
        assertEquals(listOf(55, 57, 59, 60, 62, 64, 66), (55..66).filter { it in gMajor })
        val aMinor = Tonality(9, Scale.Minor)
        assertEquals((60..71).filterNot(::isBlackKey), (60..71).filter { it in aMinor })
        for (scale in Scale.entries) for (root in 0..11) assertTrue(root + 60 in Tonality(root, scale))
    }

    @Test
    fun `every key of the scale gets its own chord`() {
        val c = Tonality(0, Scale.Major)
        val names = listOf(60, 62, 64, 65, 67, 69, 71).map { ChordDetector.detect(c.chordOn(it))!!.name(NoteNaming.Letters) }
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), names)
        assertEquals(listOf(61), c.chordOn(61))
        // The chords of five-note scales come from the seven-note scale around them.
        assertEquals(listOf(57, 60, 64), Tonality(9, Scale.Blues).chordOn(57))
        for (scale in Scale.entries) for (note in 48..59) {
            val chord = Tonality(2, scale).chordOn(note)
            assertEquals(note, chord.first())
            assertEquals(chord.sorted(), chord)
        }
    }

    @Test
    fun `without help keys are just keys`() {
        on(60)
        on(61)
        keys.noteOff(60)
        assertEquals(listOf(61), sounding)
        keys.noteOff(61)
        keys.noteOff(61)
        assertTrue(sounding.isEmpty())
    }

    @Test
    fun `keys outside the scale can be silent`() {
        keys.tonality = Tonality(0, Scale.Major)
        on(61)
        assertEquals(listOf(61), sounding)
        keys.noteOff(61)
        keys.muteOthers = true
        on(61)
        assertTrue(sounding.isEmpty())
        keys.noteOff(61)
        on(60)
        assertEquals(listOf(60), sounding)
    }

    @Test
    fun `two chords can share a string`() {
        keys.chord = OneFingerChord.Major
        on(60) // C E G
        on(64) // E G♯ B
        assertEquals(setOf(60, 64, 67, 68, 71), sounding.toSet())
        keys.noteOff(60)
        assertEquals(setOf(64, 68, 71), sounding.toSet())
        // Changing the kind of chord while a key is down must not leave a note hanging.
        keys.chord = OneFingerChord.Minor
        keys.noteOff(64)
        assertTrue(sounding.isEmpty())
        on(PianoRange.LAST)
        assertEquals(listOf(PianoRange.LAST), sounding)
    }
}
