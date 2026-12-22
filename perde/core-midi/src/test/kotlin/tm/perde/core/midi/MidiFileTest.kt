package tm.perde.core.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiFileTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun file(format: Int, division: Int, vararg tracks: ByteArray): ByteArray {
        var out = "MThd".toByteArray() + bytes(0, 0, 0, 6, 0, format, 0, tracks.size, division shr 8, division and 255)
        for (t in tracks) out += "MTrk".toByteArray() + bytes(0, 0, t.size shr 8, t.size and 255) + t
        return out
    }

    private val end = bytes(0, 0xFF, 0x2F, 0)

    @Test
    fun `a song survives writing and reading`() {
        val song = Song(
            "Deneme",
            listOf(
                SongNote(48, 0, 1_000_000, 0.5f, Hand.Left),
                SongNote(72, 0, 400_000, 0.8f, Hand.Right),
                SongNote(72, 500_000, 500_000, 1f, Hand.Right),
                SongNote(108, 1_000_000, 250_000, 0.1f, Hand.Right),
            ),
            pedal = listOf(PedalChange(0, true), PedalChange(900_000, false)),
        )
        val copy = MidiFile.read(MidiFile.write(song), "Deneme")
        assertEquals(song.notes.size, copy.notes.size)
        for ((a, b) in song.notes.zip(copy.notes)) {
            assertEquals(a.note, b.note)
            assertEquals(a.hand, b.hand)
            assertEquals(a.start.toDouble(), b.start.toDouble(), 1100.0)
            assertEquals(a.duration.toDouble(), b.duration.toDouble(), 2200.0)
            assertEquals(a.velocity, b.velocity, 0.01f)
        }
        assertEquals(listOf(true, false), copy.pedal.map { it.down }.distinct())
    }

    @Test
    fun `running status, zero-velocity note-offs and tempo changes are understood`() {
        val track = bytes(0, 0xFF, 0x51, 3, 0x0F, 0x42, 0x40) + // 1 s per quarter
            bytes(0, 0x90, 60, 100, 96, 60, 0) + // running status, off after a quarter
            bytes(0, 0xFF, 0x51, 3, 0x07, 0xA1, 0x20) + // now 0.5 s per quarter
            bytes(0, 0x90, 62, 100, 96, 62, 0) + end
        val song = MidiFile.read(file(0, 96, track), "t")
        assertEquals(listOf(60, 62), song.notes.map { it.note })
        assertEquals(listOf(1_000_000L, 500_000L), song.notes.map { it.duration })
        assertEquals(1_000_000L, song.notes[1].start)
    }

    @Test
    fun `leading silence, drums and notes outside the piano are dropped`() {
        val track = bytes(0x60, 0x99, 36, 100, 0, 0x90, 10, 90, 0x60, 0x90, 60, 100, 0x60, 0x80, 60, 0) + end
        val song = MidiFile.read(file(0, 96, track), "t")
        assertEquals(1, song.notes.size)
        assertEquals(0L, song.notes[0].start)
    }

    @Test
    fun `hands follow the tracks when there are two`() {
        fun one(note: Int) = bytes(0, 0x90, note, 100, 0x60, 0x80, note, 0) + end
        val song = MidiFile.read(file(1, 96, one(76), one(52)), "t")
        assertEquals(Hand.Left, song.notes.first { it.note == 52 }.hand)
        assertEquals(Hand.Right, song.notes.first { it.note == 76 }.hand)
    }

    @Test
    fun `a single track is split into two hands`() {
        val track = bytes(0, 0x90, 43, 90, 0, 50, 90, 0, 71, 90, 0, 74, 90) +
            bytes(0x60, 43, 0, 0, 50, 0, 0, 71, 0, 0, 74, 0) + end
        val hands = MidiFile.read(file(0, 96, track), "t").notes.associate { it.note to it.hand }
        assertEquals(mapOf(43 to Hand.Left, 50 to Hand.Left, 71 to Hand.Right, 74 to Hand.Right), hands)
    }

    @Test
    fun `garbage raises a readable error instead of crashing`() {
        assertThrows(MidiFormatException::class.java) { MidiFile.read(ByteArray(100), "t") }
        assertThrows(MidiFormatException::class.java) { MidiFile.read(ByteArray(0), "t") }
        val good = MidiFile.write(Song("x", (0 until 50).map { SongNote(40 + it, it * 1000L, 5000, 0.5f, Hand.Right) }))
        val random = java.util.Random(4)
        repeat(3000) {
            val bad = good.copyOf(1 + random.nextInt(good.size))
            repeat(6) { bad[random.nextInt(bad.size)] = random.nextInt().toByte() }
            try {
                MidiFile.read(bad, "t")
            } catch (expected: MidiFormatException) {
                assertTrue(expected.message!!.isNotEmpty())
            }
        }
    }
}
