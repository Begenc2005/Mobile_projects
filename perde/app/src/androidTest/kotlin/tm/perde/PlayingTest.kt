package tm.perde

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tm.perde.core.audio.AudioReport
import tm.perde.core.audio.AudioState
import tm.perde.core.ui.theme.ThemeId

/** The whole path on a device: finger, canvas, JNI, queue, engine, audio stream. */
@RunWith(AndroidJUnit4::class)
class PlayingTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val audio get() = compose.activity.audio
    private val preferences get() = compose.activity.preferences

    private fun report(): AudioReport = runBlocking { audio.report() }

    /**
     * Compose tests replace the display clock, and a lit stage never becomes idle. So the tests
     * step the frames themselves, in real time.
     */
    @Before
    fun takeOverTheClock() {
        compose.mainClock.autoAdvance = false
    }

    private fun run(millis: Long) {
        val end = SystemClock.uptimeMillis() + millis
        while (SystemClock.uptimeMillis() < end) frame()
    }

    private fun frame() {
        compose.mainClock.advanceTimeByFrame()
        SystemClock.sleep(8)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 20_000
        while (!condition()) {
            assertTrue("timed out waiting for $what: ${report()}", SystemClock.uptimeMillis() < end)
            frame()
        }
    }

    private fun waitForText(text: String) =
        waitFor(text) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "screenshots")
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun fingersPlayNotesThroughTheRealStream() {
        waitFor("sound") { audio.state.value == AudioState.Running }
        val keyboard = compose.onNodeWithContentDescription("Piano keyboard", substring = true)

        keyboard.performTouchInput {
            for (finger in 0 until 5) {
                down(finger, Offset(width * (finger + 0.5f) / 5.2f, height * 0.85f))
            }
        }
        waitFor("five voices") { report().activeVoices == 5 }
        run(400)
        screenshot("play")
        keyboard.performTouchInput { for (finger in 0 until 5) up(finger) }
        waitFor("silence") { report().activeVoices == 0 }
        compose.onNodeWithContentDescription("Settings").performClick()
        waitFor("settings") {
            compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
        }
        run(700)
        screenshot("settings")
    }

    /**
     * The other test's touches carry the test clock's time stamps. This one sends events through
     * the system's input pipeline with real ones, which is what the latency report is about, and
     * checks that not a single tap gets lost on the way to the engine.
     */
    @Test
    fun everySystemTouchIsPlayedAndTimed() {
        waitFor("sound") { audio.state.value == AudioState.Running }
        // Until then the system's splash window is still on top and takes the touches.
        waitFor("focus") { compose.activity.hasWindowFocus() }
        run(500)
        val keyboard = compose.onNodeWithContentDescription("Piano keyboard", substring = true)
            .fetchSemanticsNode().boundsInWindow
        compose.runOnUiThread { audio.resetMeasurements() }
        var refused = 0
        for (tap in 1..TAPS) {
            val x = keyboard.left + keyboard.width * (tap % 5 + 0.5f) / 5.2f
            val y = keyboard.top + keyboard.height * 0.8f
            var downTime = SystemClock.uptimeMillis()
            // The system can refuse an event outright, for example while a window is changing. That
            // says nothing about the app. An accepted touch, on the other hand, has to be heard.
            while (!inject(MotionEvent.ACTION_DOWN, downTime, x, y)) {
                assertTrue("the system refuses touches", ++refused < 20)
                SystemClock.sleep(200)
                downTime = SystemClock.uptimeMillis()
            }
            SystemClock.sleep(40)
            inject(MotionEvent.ACTION_UP, downTime, x, y)
            val deadline = SystemClock.uptimeMillis() + 3_000
            while (report().measuredNotes < tap) {
                assertTrue("tap $tap was lost: ${report()}", SystemClock.uptimeMillis() < deadline)
                SystemClock.sleep(10)
            }
        }
        val report = report()
        Log.i("PerdeTest", "report after $TAPS system touches, $refused refused: $report")
        assertEquals("$report", TAPS.toLong(), report.measuredNotes)
        assertTrue("$report", report.averageInputDelayMs > 0.0 && report.maxInputDelayMs < 1_000.0)
    }

    /** Returns whether the system delivered the event. */
    private fun inject(action: Int, downTime: Long, x: Float, y: Float): Boolean {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        val delivered =
            InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)
        event.recycle()
        return delivered
    }

    @Test
    fun aSongPlaysFromTheListToTheResult() {
        waitFor("the grand") { audio.state.value == AudioState.Running && audio.loading.value == 1f }
        compose.onNodeWithText("Songs").performClick()
        waitForText("Ode to Joy")
        run(700)
        screenshot("songs")
        compose.onNodeWithText("Ode to Joy").performClick()
        waitForText("Start")
        run(700)
        compose.onNodeWithText("Listen").performClick()
        run(200)
        compose.onNodeWithText("Start").performClick()
        // Counted in frames: on an emulator the stepped clock runs much slower than real time.
        var most = 0
        var loudest = 0f
        var frames = 0
        while (frames++ < 1_200 && (most < 3 || loudest < 0.004f)) {
            frame()
            most = maxOf(most, report().activeVoices)
            loudest = maxOf(loudest, audio.loudness())
        }
        screenshot("game")
        Log.i("PerdeTest", "song: $most voices at once, loudness $loudest")
        assertTrue("$most voices", most >= 3)
        assertTrue("loudness $loudest", loudest > 0.003f)
    }

    /** A graphics driver that chokes on one of the scenes would take the whole process with it. */
    @Test
    fun everyThemeDrawsOnThisDevice() {
        waitFor("sound") { audio.state.value == AudioState.Running }
        compose.mainClock.advanceTimeBy(3_000) // the curtain opens
        val keyboard = compose.onNodeWithContentDescription("Piano keyboard", substring = true)
        for (theme in ThemeId.entries) {
            runBlocking { preferences.update { it.copy(theme = theme) } }
            run(700)
            keyboard.performTouchInput {
                for (finger in 0 until 3) down(finger, Offset(width * (finger * 2 + 1) / 6.4f, height * 0.85f))
            }
            run(500)
            screenshot("theme-$theme")
            keyboard.performTouchInput { for (finger in 0 until 3) up(finger) }
            Log.i("PerdeTest", "$theme drawn")
        }
        runBlocking { preferences.update { it.copy(theme = ThemeId.ConcertHall) } }
        // A slow device plays in front of the painted scenes. The gallery always shows the real ones.
        compose.onNodeWithContentDescription("Themes").performClick()
        run(1_500)
        for (name in listOf("Concert Hall", "Under the Sea", "Night City", "Watercolour")) {
            compose.onNodeWithText(name).performScrollTo()
            run(600)
            screenshot("gallery-${name.replace(' ', '-')}")
        }
    }

    @Test
    fun soundStopsInTheBackgroundAndComesBack() {
        waitFor("sound") { audio.state.value == AudioState.Running }
        val audio = audio
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        waitFor("the stream to close") { !runBlocking { audio.report() }.running }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor("sound to return") { audio.state.value == AudioState.Running && report().running }
    }

    private companion object {
        const val TAPS = 120
    }
}
