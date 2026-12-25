package tm.perde.core.audio

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    private fun noteOn(note: Int, velocity: Float, timeNanos: Long = 0) =
        NativePiano.post(NativePiano.NOTE_ON, note, velocity, 0, timeNanos, 0)

    private fun noteOff(note: Int) = NativePiano.post(NativePiano.NOTE_OFF, note, 0f, 0, 0, 0)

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
            noteOn(note, 0.8f, SystemClock.uptimeMillis() * 1_000_000)
        }
        waitUntil("ten voices") { report()[11] == 10.0 }
        assertEquals("measured notes", 10.0, report()[13], 0.0)
        assertTrue("input delay ${report()[14]}", report()[14] in 0.0..1_000.0)
        for (note in 48 until 58) noteOff(note)
        waitUntil("silence") { report()[11] == 0.0 }
    }

    @Test
    fun sustainKeepsReleasedNotes() {
        NativePiano.post(NativePiano.SUSTAIN, 0, 1f, 0, 0, 0)
        noteOn(60, 0.8f)
        waitUntil("one voice") { report()[11] == 1.0 }
        noteOff(60)
        SystemClock.sleep(700)
        assertEquals(1.0, report()[11], 0.0)
        NativePiano.post(NativePiano.SUSTAIN, 0, 0f, 0, 0, 0)
        waitUntil("silence") { report()[11] == 0.0 }
    }

    @Test
    fun survivesRapidReopeningWhileNotesArrive() {
        repeat(15) {
            noteOn(40 + it, 0.9f)
            NativePiano.stop()
            assertTrue(NativePiano.start())
            noteOn(60 + it, 0.9f)
        }
        waitUntil("sound after reopening") { report()[11] >= 1.0 }
    }

    @Test
    fun everyInstrumentLoadsFromTheApp() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        for (id in InstrumentId.entries) {
            val begin = SystemClock.elapsedRealtime()
            assertEquals(null, NativePiano.loadAsset(assets, "instruments/${id.file}.sf3", id.gain, false))
            assertEquals(1f, NativePiano.loadProgress(), 0f)
            Log.i("PerdeTest", "$id loaded in ${SystemClock.elapsedRealtime() - begin} ms")
            noteOn(60, 0.8f)
            waitUntil("$id sounds") { NativePiano.loudness() > 0.002f }
            noteOff(60)
        }
        assertTrue(NativePiano.loadAsset(assets, "instruments/none.sf3", 1f, false) != null)
    }

    @Test
    fun aSecondInstrumentAndEveryEffectSoundTogether() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        assertEquals(null, NativePiano.loadAsset(assets, "instruments/felt.sf3", 1.9f, false))
        assertEquals(null, NativePiano.loadAsset(assets, "instruments/strings.sf3", 1.5f, true))
        for (type in listOf(NativePiano.WARMTH, NativePiano.TREMOLO, NativePiano.SHIMMER, NativePiano.LAYER_LEVEL)) {
            NativePiano.post(type, 0, 0.7f, NativePiano.PLAYER, 0, 0)
        }
        noteOn(60, 0.8f)
        waitUntil("both instruments") { report()[11] == 2.0 }
        waitUntil("sound") { NativePiano.loudness() > 0.002f }
        noteOff(60)
        NativePiano.clearLayer()
        for (type in listOf(NativePiano.WARMTH, NativePiano.TREMOLO, NativePiano.SHIMMER)) {
            NativePiano.post(type, 0, 0f, NativePiano.PLAYER, 0, 0)
        }
    }

    @Test
    fun scheduledNotesWaitForTheirTime() {
        val now = System.nanoTime()
        NativePiano.post(NativePiano.NOTE_ON, 60, 0.8f, NativePiano.SONG, 0, now + 600_000_000)
        SystemClock.sleep(250)
        assertEquals(0.0, report()[11], 0.0)
        waitUntil("the scheduled note") { report()[11] == 1.0 }
        NativePiano.post(NativePiano.STOP_CHANNEL, 0, 0f, NativePiano.SONG, 0, 0)
        waitUntil("silence") { report()[11] == 0.0 }
    }
}
