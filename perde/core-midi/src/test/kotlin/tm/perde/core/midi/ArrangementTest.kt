package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangementTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private class Part(val name: String, val program: Int, val notes: List<Triple<Int, Int, Int>>)

    /** Notes are pitch, start and length in quarter notes. */
    private fun band(vararg parts: Part): ByteArray {
        val chunks = parts.mapIndexed { channel, p ->
            val events = p.notes.flatMap { (pitch, start, length) ->
                listOf(start * 96 to bytes(0x90 or channel, pitch, 90), (start + length) * 96 - 2 to bytes(0x80 or channel, pitch, 0))
            }.sortedBy { it.first }
            var out = bytes(0, 0xFF, 3, p.name.length) + p.name.toByteArray() + bytes(0, 0xC0 or channel, p.program)
            var last = 0
            for ((tick, data) in events) {
                val delta = tick - last
                out += (if (delta >= 128) bytes(0x80 or (delta shr 7), delta and 127) else bytes(delta)) + data
                last = tick
            }
            out + bytes(0, 0xFF, 0x2F, 0)
        }
        var file = "MThd".toByteArray() + bytes(0, 0, 0, 6, 0, 1, 0, chunks.size, 0, 96)
        for (c in chunks) file += "MTrk".toByteArray() + bytes(0, 0, c.size shr 8, c.size and 255) + c
        return file
    }

    private val tune = listOf(64, 65, 67, 72, 71, 69, 67, 65)

    private fun song() = MidiFile.read(
        band(
            Part("Strings", 48, (0..1).flatMap { bar -> listOf(60, 64, 67, 72, 76).map { Triple(it, bar * 4, 4) } }),
            Part("Vocal", 52, tune.mapIndexed { i, n -> Triple(n, i, 1) }),
            Part("Bass", 33, (0 until 8).map { Triple(if (it < 4) 36 else 31, it, 1) }),
            Part("Guitar", 25, (0 until 8).flatMap { listOf(Triple(52, it, 1), Triple(55, it, 1), Triple(60, it, 1)) }),
        ),
        "Band",
    )

    @Test
    fun `the singer becomes the right hand and the bass the left`() {
        val song = song()
        val right = song.notes.filter { it.hand == Hand.Right }.groupBy { it.start }.values.map { c -> c.maxOf { it.note } }
        assertEquals(tune, right)
        val bass = song.notes.filter { it.hand == Hand.Left }.groupBy { it.start }.toSortedMap().values.map { c -> c.minOf { it.note } }
        assertEquals(36, bass.first())
        assertTrue(bass.contains(31))
    }

    @Test
    fun `a band fits two hands`() {
        for ((time, chord) in song().notes.groupBy { it.start }) {
            for ((hand, notes) in chord.groupBy { it.hand }) {
                assertTrue("$hand at $time: $notes", notes.size <= 3)
                assertTrue("$hand at $time: $notes", notes.maxOf { it.note } - notes.minOf { it.note } <= 12)
            }
            assertEquals(chord.size, chord.map { it.note }.toSet().size)
        }
    }

    @Test
    fun `the easy version has one note per hand and time to find it`() {
        val runs = (0 until 200).map { SongNote(60 + it % 24, it * 90_000L, 85_000, 0.6f, Hand.Right) } +
            (0 until 80).flatMap { i -> listOf(40, 47, 52).map { SongNote(it, i * 225_000L, 200_000, 0.5f, Hand.Left) } }
        val easy = Song("x", runs.sortedWith(Song.noteOrder)).easy()
        for (hand in Hand.entries) {
            val notes = easy.notes.filter { it.hand == hand }
            assertTrue(notes.size > 15)
            for ((a, b) in notes.zipWithNext()) {
                assertTrue("$hand: $a, $b", b.start - a.start >= 230_000)
                assertTrue("$hand overlaps: $a, $b", a.end <= b.start)
            }
        }
        assertTrue(Song("x", runs).isDemanding())
    }

    @Test
    fun `a grace note makes way for the note it decorates`() {
        val notes = listOf(
            SongNote(71, 0, 60_000, 0.5f, Hand.Right),
            SongNote(72, 80_000, 500_000, 0.6f, Hand.Right),
            SongNote(74, 600_000, 500_000, 0.6f, Hand.Right),
        )
        assertEquals(listOf(72, 74), Song("x", notes).easy().notes.map { it.note })
    }

    @Test
    fun `a simple tune stays as it is`() {
        val notes = (0 until 60).map { SongNote(60 + it % 12, it * 500_000L, 450_000, 0.6f, Hand.Right) }
        val song = Song("x", notes)
        assertEquals(notes.map { it.note }, song.easy().notes.map { it.note })
        assertTrue(!song.isDemanding())
    }
}
