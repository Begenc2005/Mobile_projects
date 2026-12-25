package tm.perde.core.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiParserTest {
    private fun parse(vararg bytes: Int): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        val data = ByteArray(bytes.size + 2) { if (it < 2) 0x55 else bytes[it - 2].toByte() }
        parseMidi(data, 2, bytes.size, onNote = { note, velocity -> out += note to (velocity * 127).toInt() })
        return out
    }

    @Test
    fun `note on, note off and running through other messages`() {
        assertEquals(
            listOf(60 to 100, 64 to 1, 60 to 0, 64 to 0),
            parse(0x90, 60, 100, 0xF8, 0x91, 64, 1, 0xB0, 64, 127, 0xC0, 5, 0x80, 60, 64, 0x90, 64, 0),
        )
    }

    @Test
    fun `pedals are heard and other controllers are not`() {
        val heard = mutableListOf<Pair<Pedal?, Int>>()
        val data = intArrayOf(0xB0, 64, 127, 0xB2, 67, 20, 0xB0, 1, 90, 0xB0, 66, 0).map { it.toByte() }.toByteArray()
        parseMidi(data, 0, data.size, { _, _ -> error("no notes here") }) { control, value -> heard += pedalOf(control) to value }
        assertEquals(listOf(Pedal.Sustain to 127, Pedal.Soft to 20, null to 90, Pedal.Sostenuto to 0), heard)
    }

    @Test
    fun `cut off messages are ignored`() {
        assertEquals(emptyList<Pair<Int, Int>>(), parse(0x90, 60))
        assertEquals(emptyList<Pair<Int, Int>>(), parse(0xFE))
    }
}
