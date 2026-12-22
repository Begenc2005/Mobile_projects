package tm.perde.feature.piano.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tm.perde.core.audio.NoteSink
import tm.perde.core.ui.preferences.TouchCurve

internal class RecordingSink : NoteSink {
    val log = mutableListOf<String>()
    val velocities = mutableListOf<Float>()
    val times = mutableListOf<Long>()
    val sounding = mutableSetOf<Int>()

    override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
        log += "+$note"
        velocities += velocity
        times += eventTimeNanos
        sounding += note
    }

    override fun noteOff(note: Int) {
        log += "-$note"
        sounding -= note
    }
}

class TouchTrackerTest {
    private val sink = RecordingSink()
    private val tracker = TouchTracker(sink)
    private val geometry = KeyboardGeometry(5200f, 1000f, firstWhite = 0f, visibleWhites = 52f)

    private fun x(note: Int) = geometry.left(note) + geometry.widthOf(note) / 2

    @Before
    fun setUp() {
        tracker.geometry = geometry
    }

    @Test
    fun `press and lift`() {
        tracker.down(1, x(60), 900f, 77)
        tracker.up(1)
        assertEquals(listOf("+60", "-60"), sink.log)
        assertEquals(listOf(77L), sink.times)
    }

    @Test
    fun `ten fingers sound ten notes at once`() {
        val chord = listOf(48, 50, 52, 53, 55, 60, 62, 64, 65, 67)
        chord.forEachIndexed { finger, note -> tracker.down(finger.toLong(), x(note), 900f, 0) }
        assertEquals(chord.toSet(), sink.sounding)
        chord.indices.forEach { tracker.up(it.toLong()) }
        assertTrue(sink.sounding.isEmpty())
    }

    @Test
    fun `sliding a finger plays a glissando`() {
        tracker.down(1, x(60), 900f, 0)
        for (note in listOf(62, 64, 65)) tracker.move(1, x(note), 900f, 0)
        tracker.up(1)
        assertEquals(listOf("+60", "-60", "+62", "-62", "+64", "-64", "+65", "-65"), sink.log)
    }

    @Test
    fun `moving within a key does not repeat it`() {
        tracker.down(1, x(60), 700f, 0)
        tracker.move(1, x(60) + 20f, 950f, 0)
        assertEquals(listOf("+60"), sink.log)
    }

    @Test
    fun `a key shared by two fingers sounds until both have left`() {
        tracker.down(1, x(60) - 20f, 900f, 0)
        tracker.down(2, x(60) + 20f, 900f, 0)
        tracker.up(1)
        assertEquals(listOf("+60", "+60"), sink.log)
        tracker.up(2)
        assertEquals(listOf("+60", "+60", "-60"), sink.log)
    }

    @Test
    fun `leaving the keyboard ends the note and coming back starts one`() {
        tracker.down(1, x(60), 900f, 0)
        tracker.move(1, x(60), -40f, 0)
        assertTrue(sink.sounding.isEmpty())
        tracker.move(1, x(62), 900f, 0)
        assertEquals(setOf(62), sink.sounding)
    }

    @Test
    fun `a cancelled gesture leaves nothing hanging`() {
        for (finger in 0..4) tracker.down(finger.toLong(), x(60 + finger * 2), 900f, 0)
        tracker.releaseAll()
        assertTrue(sink.sounding.isEmpty())
        tracker.move(0, x(72), 900f, 0)
        assertTrue(sink.sounding.isEmpty())
    }

    @Test
    fun `slots are reused after many taps`() {
        repeat(500) { tap ->
            tracker.down(tap.toLong(), x(60), 900f, 0)
            tracker.up(tap.toLong())
        }
        assertEquals(1000, sink.log.size)
    }

    @Test
    fun `touching lower plays louder on every curve`() {
        for (curve in TouchCurve.entries) {
            tracker.curve = curve
            sink.velocities.clear()
            for (y in listOf(100f, 400f, 700f, 990f)) {
                tracker.down(1, x(62), y, 0)
                tracker.up(1)
            }
            assertEquals(sink.velocities.sorted(), sink.velocities)
            assertEquals(1f, sink.velocities.last(), 1e-3f)
            assertTrue(sink.velocities.first() in 0.1f..0.7f)
        }
    }

    @Test
    fun `curves differ in the middle of the key`() {
        assertTrue(TouchCurve.Light.velocityAt(0.5f) > TouchCurve.Balanced.velocityAt(0.5f))
        assertTrue(TouchCurve.Balanced.velocityAt(0.5f) > TouchCurve.Firm.velocityAt(0.5f))
    }
}
