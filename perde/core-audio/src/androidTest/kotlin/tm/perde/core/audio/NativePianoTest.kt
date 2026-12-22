package tm.perde.core.audio

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the real JNI bridge and a real Oboe stream. Needs a device or an emulator. */
@RunWith(AndroidJUnit4::class)
class NativePianoTest {
    private val report = DoubleArray(NativePiano.REPORT_SIZE)

    private fun report(): DoubleArray = report.also(NativePiano::report)

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (!condition()) {
            assertTrue("timed out: $what ${report().toList()}", SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(20)
        }
    }

    @Before
    fun open() {
        assertTrue("stream did not open", NativePiano.start())
        NativePiano.resetStats()
    }

    @After
    fun close() = NativePiano.stop()

    @Test
    fun streamRunsAtANativeRate() {
        val r = report()
        assertEquals(1.0, r[0], 0.0)
        assertTrue("sample rate ${r[4]}", r[4] >= 8_000)
        assertTrue("burst ${r[5]}", r[5] > 0)
    }

    @Test
    fun tenNotesReachTheEngineAndFadeAfterRelease() {
        for (note in 48 until 58) {
            NativePiano.noteOn(note, 0.8f, SystemClock.uptimeMillis() * 1_000_000)
        }
        waitUntil("ten voices") { report()[11] == 10.0 }
        assertEquals("measured notes", 10.0, report()[13], 0.0)
        assertTrue("input delay ${report()[14]}", report()[14] in 0.0..1_000.0)
        for (note in 48 until 58) NativePiano.noteOff(note)
        waitUntil("silence") { report()[11] == 0.0 }
    }

    @Test
    fun sustainKeepsReleasedNotes() {
        NativePiano.sustain(true)
        NativePiano.noteOn(60, 0.8f, 0)
        waitUntil("one voice") { report()[11] == 1.0 }
        NativePiano.noteOff(60)
        SystemClock.sleep(700)
        assertEquals(1.0, report()[11], 0.0)
        NativePiano.sustain(false)
        waitUntil("silence") { report()[11] == 0.0 }
    }

    @Test
    fun survivesRapidReopeningWhileNotesArrive() {
        repeat(15) {
            NativePiano.noteOn(40 + it, 0.9f, 0)
            NativePiano.stop()
            assertTrue(NativePiano.start())
            NativePiano.noteOn(60 + it, 0.9f, 0)
        }
        waitUntil("sound after reopening") { report()[11] >= 1.0 }
    }
}
