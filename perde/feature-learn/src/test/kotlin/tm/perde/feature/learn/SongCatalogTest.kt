package tm.perde.feature.learn

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.ChordDetector
import tm.perde.core.midi.Hand
import tm.perde.core.midi.NoteNaming

class SongCatalogTest {
    private val songs = File("src/main/assets/songs").listFiles()!!.sorted()
        .map { SongCatalog.parse(it.name, it.readText()) }

    private fun song(id: String) = songs.first { it.id == id }.song

    private fun melody(id: String) = song(id).notes.filter { it.hand == Hand.Right }
        .groupBy { it.start }.toSortedMap().values.map { chord -> chord.maxOf { it.note } }

    /** Pitches relative to the first note, which is how a tune is recognized. */
    private fun shape(id: String, count: Int) = melody(id).take(count).let { m -> m.map { it - m[0] } }

    @Test
    fun `every piece parses, has two hands and a sensible length`() {
        assertEquals(23, songs.size)
        assertEquals(songs.size, songs.map { it.id }.toSet().size)
        for (s in songs) {
            assertTrue(s.id, s.level in 1..5)
            assertTrue(s.id, s.song.hasHand(Hand.Left) && s.song.hasHand(Hand.Right))
            assertTrue("${s.id} lasts ${s.song.duration}", s.song.duration in 14_000_000L..200_000_000L)
            assertTrue(s.id, s.song.barLines.size >= 8)
        }
    }

    @Test
    fun `no key is struck twice at once or needs an impossible hand`() {
        for (s in songs) {
            for ((time, chord) in s.song.notes.groupBy { it.start }) {
                assertEquals("${s.id} at $time", chord.size, chord.map { it.note }.toSet().size)
                for (hand in chord.groupBy { it.hand }.values) {
                    assertTrue("${s.id} at $time", hand.size <= 5)
                }
            }
        }
    }

    @Test
    fun `the tunes begin the way everybody knows them`() {
        assertEquals(listOf(0, 0, 7, 7, 9, 9, 7), shape("twinkle", 7))
        assertEquals(listOf(0, 0, 1, 3, 3, 1, 0, -2, -4, -4, -2, 0), shape("ode_to_joy", 12))
        assertEquals(listOf(0, 0, 2, 0, 5, 4), shape("happy_birthday", 6))
        assertEquals(listOf(0, 2, 0, -3), shape("silent_night", 4))
        assertEquals(listOf(0, -1, 0, -1, 0, -5, -2, -4, -7), shape("fur_elise", 9))
        assertEquals(listOf(0, -7, -5, -3, -2, 0, -7, -7), shape("minuet", 8))
        assertEquals(listOf(0, -2, -3, -2, 1), shape("turkish_march", 5))
        assertEquals(listOf(0, 1, 2, 10, 2, 10, 2, 10), shape("entertainer", 8))
    }

    @Test
    fun `the harmony of the prelude is intact`() {
        val prelude = song("prelude_in_c")
        val names = prelude.barLines.take(4).mapIndexed { i, from ->
            val to = prelude.barLines[i + 1]
            ChordDetector.detect(prelude.notes.filter { it.start in from until to }.map { it.note })
                ?.name(NoteNaming.Letters)
        }
        assertEquals(listOf("C", "Dm7/C", "G7/B", "C"), names)
    }
}
