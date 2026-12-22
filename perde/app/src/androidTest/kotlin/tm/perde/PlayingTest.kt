package tm.perde

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(10_000) { condition() }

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
        audio.resetMeasurements()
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
        assertEquals(5L, report().measuredNotes)
        Log.i("PerdeTest", "report after playing: ${report()}")

        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithContentDescription("Back").assertExists()
        compose.waitForIdle()
        screenshot("settings")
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
}
