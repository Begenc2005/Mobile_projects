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
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tm.perde.core.audio.AudioReport
import tm.perde.core.audio.AudioState

/** The whole path on a device: finger, canvas, JNI, queue, engine, audio stream. */
@RunWith(AndroidJUnit4::class)
class PlayingTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val audio get() = compose.activity.audio

    private fun report(): AudioReport = runBlocking { audio.report() }

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(20_000) { condition() }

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
        waitFor { audio.state.value == AudioState.Running }
        val keyboard = compose.onNodeWithContentDescription("Piano keyboard", substring = true)

        keyboard.performTouchInput {
            for (finger in 0 until 5) {
                down(finger, Offset(width * (finger + 0.5f) / 5.2f, height * 0.85f))
            }
        }
        waitFor { report().activeVoices == 5 }
        compose.waitForIdle()
        screenshot("play")
        keyboard.performTouchInput { for (finger in 0 until 5) up(finger) }
        waitFor { report().activeVoices == 0 }
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Back").assertExists()
        compose.waitForIdle()
        screenshot("settings")
    }

    /**
     * The other test's touches carry the test clock's time stamps. This one sends events through
     * the system's input pipeline with real ones, which is what the latency report is about, and
     * checks that not a single tap gets lost on the way to the engine.
     */
    @Test
    fun everySystemTouchIsPlayedAndTimed() {
        waitFor { audio.state.value == AudioState.Running }
        // Until then the system's splash window is still on top and takes the touches.
        waitFor { compose.activity.hasWindowFocus() }
        compose.waitForIdle()
        val keyboard = compose.onNodeWithContentDescription("Piano keyboard", substring = true)
            .fetchSemanticsNode().boundsInWindow
        compose.runOnUiThread { audio.resetMeasurements() }
        for (tap in 1..TAPS) {
            val x = keyboard.left + keyboard.width * (tap % 5 + 0.5f) / 5.2f
            val y = keyboard.top + keyboard.height * 0.8f
            val downTime = SystemClock.uptimeMillis()
            inject(MotionEvent.ACTION_DOWN, downTime, x, y)
            SystemClock.sleep(40)
            inject(MotionEvent.ACTION_UP, downTime, x, y)
            val deadline = SystemClock.uptimeMillis() + 3_000
            while (report().measuredNotes < tap) {
                assertTrue("tap $tap was lost: ${report()}", SystemClock.uptimeMillis() < deadline)
                SystemClock.sleep(10)
            }
        }
        val report = report()
        Log.i("PerdeTest", "report after $TAPS system touches: $report")
        assertEquals("$report", TAPS.toLong(), report.measuredNotes)
        assertTrue("$report", report.averageInputDelayMs > 0.0 && report.maxInputDelayMs < 1_000.0)
    }

    private fun inject(action: Int, downTime: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        assertTrue(
            InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true),
        )
        event.recycle()
    }

    @Test
    fun aSongPlaysFromTheListToTheResult() {
        waitFor { audio.state.value == AudioState.Running && audio.loading.value == 1f }
        compose.onNodeWithText("Songs").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Ode to Joy").fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("songs")
        compose.onNodeWithText("Ode to Joy").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Start").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Listen").performClick()
        compose.onNodeWithText("Start").performClick()
        // The song runs on the display's clock, so give it real time instead of waiting for idle.
        compose.mainClock.autoAdvance = false
        val until = SystemClock.uptimeMillis() + 7_000
        var most = 0
        var loudest = 0f
        while (SystemClock.uptimeMillis() < until) {
            compose.mainClock.advanceTimeByFrame()
            most = maxOf(most, report().activeVoices)
            loudest = maxOf(loudest, audio.loudness())
            SystemClock.sleep(8)
        }
        screenshot("game")
        Log.i("PerdeTest", "song: $most voices at once, loudness $loudest")
        assertTrue("$most voices", most >= 3)
        assertTrue("loudness $loudest", loudest > 0.01f)
    }

    @Test
    fun soundStopsInTheBackgroundAndComesBack() {
        waitFor { audio.state.value == AudioState.Running }
        val audio = audio
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.waitUntil(5_000) { !runBlocking { audio.report() }.running }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor { audio.state.value == AudioState.Running && report().running }
    }

    private companion object {
        const val TAPS = 40
    }
}
