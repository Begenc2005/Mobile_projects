package tm.perde.feature.piano

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.NoteSink
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.isBlackKey
import tm.perde.core.ui.theme.PerdeTheme

@RunWith(AndroidJUnit4::class)
class PlayScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private class Sink : NoteSink {
        val sounding = mutableSetOf<Int>()
        val played = mutableListOf<Int>()

        override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
            sounding += note
            played += note
        }

        override fun noteOff(note: Int) {
            sounding -= note
        }
    }

    private val sink = Sink()

    private fun show(state: PlayUiState, onSustain: () -> Unit = {}) = compose.setContent {
        PerdeTheme {
            PlayContent(
                state = state,
                notes = sink,
                onShiftOctave = { _, _ -> },
                onToggleSustain = onSustain,
                onOpenSettings = {},
            )
        }
    }

    private fun screenshot(name: String) {
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val running = PlayUiState(naming = NoteNaming.Solfege, audio = AudioState.Running)

    @Test
    @Config(qualifiers = "tr-rTR-w891dp-h411dp-xxhdpi")
    fun tenFingersOnAPhoneInLandscape() {
        show(running)
        compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
            .performTouchInput {
                for (finger in 0 until 10) {
                    down(finger, Offset(width * (finger + 0.5f) / 10.5f, height * 0.85f))
                }
            }
        assertEquals(10, sink.sounding.size)
        compose.mainClock.advanceTimeBy(300)
        screenshot("play-landscape-ten-fingers")
        compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
            .performTouchInput { for (finger in 0 until 10) up(finger) }
        assertTrue(sink.sounding.isEmpty())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "tr-rTR-w891dp-h411dp-xxhdpi")
    fun fastGlissandoSkipsNoWhiteKey() {
        show(running)
        val keyboard = compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
        // ui-test passes batched samples on without converting them from node to root coordinates.
        val origin = keyboard.fetchSemanticsNode().positionInRoot
        keyboard.performTouchInput {
            down(Offset(5f, height * 0.9f))
            // Batched samples, the way a real panel reports a fast swipe.
            val times = (1L..60L).map { it - 61 }
            val points = (1..60).map {
                origin + Offset(5f + (width - 10f) * it / 61f, height * 0.9f)
            }
            updatePointerTo(0, Offset(width - 5f, height * 0.9f))
            moveWithHistoryMultiPointer(times, listOf(points), delayMillis = 61)
            up()
        }
        val whites = (sink.played.min()..sink.played.max()).count { !isBlackKey(it) }
        assertEquals(sink.played.toString(), whites, sink.played.size)
        assertEquals(visibleWhitesFor(891.dp), whites)
        assertTrue(sink.sounding.isEmpty())
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
    fun portraitPhone() {
        show(running.copy(naming = NoteNaming.Letters, sustain = true))
        screenshot("play-portrait")
    }

    @Test
    @Config(qualifiers = "tr-rTR-w1280dp-h800dp-xhdpi")
    fun tablet() {
        show(running.copy(audio = AudioState.Interrupted))
        screenshot("play-tablet-interrupted")
        compose.onNodeWithText("Sesi başka bir uygulama", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "tr-rTR-w640dp-h360dp-xhdpi")
    fun sustainButtonReportsClicks() {
        var toggles = 0
        show(running) { toggles++ }
        compose.onNodeWithText("Uzatma").performClick()
        assertEquals(1, toggles)
        screenshot("play-small-phone")
    }
}
