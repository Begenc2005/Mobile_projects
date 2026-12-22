package tm.perde.feature.piano

import java.lang.reflect.Proxy
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.audio.PianoAudio
import tm.perde.core.midi.PianoRange
import tm.perde.core.ui.stage.StageState

class LooperTest {
    private class Sound(val note: Int, val due: Long, val on: Boolean)

    private val nothing = Proxy.newProxyInstance(
        PianoAudio::class.java.classLoader, arrayOf(PianoAudio::class.java),
    ) { _, method, _ -> error("${method.name} is not expected") } as PianoAudio

    private inner class Audio : PianoAudio by nothing {
        val sounds = ArrayList<Sound>()
        var bar = 0L
        override fun barNanos() = bar
        override fun scheduleNoteOn(note: Int, velocity: Float, dueNanos: Long) {
            sounds += Sound(note, dueNanos, true)
        }

        override fun scheduleNoteOff(note: Int, dueNanos: Long) {
            sounds += Sound(note, dueNanos, false)
        }

        override fun schedulePedal(down: Boolean, dueNanos: Long) = Unit
        override fun stopSong() {
            sounds.removeAll { it.due > now }
        }
    }

    private val second = 1_000_000_000L
    private var now = 1000 * second
    private val audio = Audio()
    private val stage = StageState()
    private val heard = ArrayList<Int>()
    private val looper = Looper(audio, stage, {}, { note, velocity, _ -> if (velocity > 0) heard += note })

    /** Frames of uneven length, as on a real screen; the drums keep starting new bars meanwhile. */
    private fun run(seconds: Double, bar: Long = 0, drift: Double = 1.0) {
        val end = now + (seconds * second).toLong()
        var i = 0
        while (now < end) {
            now = minOf(end, now + if (i++ % 9 == 4) 33_000_000 else 16_600_000)
            if (bar > 0) while (audio.bar + (bar * drift).toLong() <= now) audio.bar += (bar * drift).toLong()
            looper.frame(now)
        }
    }

    private fun tap(note: Int, bar: Long = 0, seconds: Double = 0.2) {
        looper.onNoteOn(note, note, 0.7f, now, bar)
        run(seconds, bar)
        looper.onNoteOff(note, now)
    }

    private fun starts(note: Int) = audio.sounds.filter { it.on && it.note == note }.map { it.due }

    @Test
    fun `without a beat the loop is as long as it was played`() {
        looper.press(now, 0)
        assertEquals(LoopPhase.Armed, looper.state.phase)
        run(3.0) // thinking first costs nothing
        val first = now
        tap(60)
        run(0.8)
        tap(64)
        run(0.8)
        looper.press(now, 0) // two seconds after the first note
        val length = now - first
        run(7.0)
        val notes = starts(60)
        assertEquals(listOf(1L, 2L, 3L, 4L).map { first + it * length }, notes)
        assertEquals(notes.map { it + second }, starts(64))
        assertEquals("every note is let go", audio.sounds.count { it.on }, audio.sounds.count { !it.on })
        assertTrue(heard.size >= 6)
    }

    @Test
    fun `with drums the loop is a whole number of bars from the bar line`() {
        val bar = 2 * second
        audio.bar = now
        run(0.5, bar)
        looper.press(now, bar)
        run(1.42, bar) // the first note comes 80 ms before the next bar
        val line = audio.bar + bar
        tap(60, bar)
        run(3.65, bar) // and the button a little early, too
        looper.press(now, bar)
        run(9.0, bar)
        val notes = starts(60)
        assertTrue(notes.size >= 2)
        // The early note stays early: 80 ms before the bar line, every four seconds.
        for (due in notes) assertEquals(-80.0, ((due - line) - Math.round((due - line) / 4e9) * 4 * second) / 1e6, 0.1)
        assertEquals(4 * second, notes[1] - notes[0])
    }

    @Test
    fun `the loop follows drums whose clock runs a little fast`() {
        val bar = 2 * second
        audio.bar = now
        looper.press(now, bar)
        tap(60, bar)
        run(1.7, bar)
        looper.press(now, bar)
        run(60.0, bar, drift = 0.999)
        val last = starts(60).last()
        val away = Math.floorMod(last - audio.bar + bar / 2, bar) - bar / 2
        assertTrue("${away / 1e6} ms from the beat", abs(away) < 5_000_000)
    }

    @Test
    fun `layers are added, taken away and light up their keys`() {
        looper.press(now, 0)
        tap(60)
        run(1.8)
        looper.press(now, 0)
        run(0.5)
        looper.press(now, 0)
        assertEquals(LoopState(LoopPhase.Overdubbing, 2), looper.state)
        tap(67)
        run(0.3)
        looper.press(now, 0)
        assertEquals(LoopState(LoopPhase.Playing, 2), looper.state)
        audio.sounds.clear()
        run(4.1)
        assertEquals(2, starts(67).size)
        looper.undo(now)
        assertEquals(LoopState(LoopPhase.Playing, 1), looper.state)
        audio.sounds.clear()
        run(4.1)
        assertTrue(starts(67).isEmpty())
        assertTrue(starts(60).size >= 2)
        // A layer in which nothing was played does not count.
        looper.press(now, 0)
        run(1.0)
        looper.press(now, 0)
        assertEquals(1, looper.state.layers)
        looper.clear()
        assertEquals(LoopState(), looper.state)
        assertTrue((PianoRange.FIRST..PianoRange.LAST).none(stage::isDown))
        assertNull(looper.toSong("t"))
    }

    @Test
    fun `a faster beat makes the loop faster`() {
        val bar = 2 * second
        audio.bar = now
        looper.press(now, bar)
        tap(60, bar)
        run(0.8, bar)
        tap(62, bar)
        run(0.7, bar)
        looper.press(now, bar)
        run(1.0, bar)
        looper.retime(bar / 2, now)
        audio.bar = now
        audio.sounds.clear()
        run(6.0, bar / 2)
        val notes = starts(60).drop(1)
        for ((a, b) in notes.zipWithNext()) assertEquals(1000.0, (b - a) / 1e6, 1.0)
        assertEquals(500.0, (starts(62).last { it > starts(60)[2] } - starts(60).last { it < starts(62).last() }) / 1e6, 5.0)
    }

    @Test
    fun `a loop can be kept as a song`() {
        looper.press(now, 0)
        tap(48)
        run(0.8)
        tap(72)
        run(0.8)
        looper.press(now, 0)
        val song = looper.toSong("Döngü")!!
        assertEquals(16, song.notes.count { it.note == 48 })
        assertEquals(2_000_000.0, (song.notes[2].start - song.notes[0].start).toDouble(), 40_000.0)
    }
}
