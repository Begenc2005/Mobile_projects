package tm.perde.feature.settings

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.perde.core.audio.AudioReport
import tm.perde.core.ui.Language
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.TouchCurve
import tm.perde.core.ui.theme.PerdeTheme
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val report = AudioReport(
        running = true, exclusive = true, lowLatency = true, aaudio = true, sampleRate = 48_000,
        framesPerBurst = 96, bufferFrames = 192, underruns = 0, restarts = 0,
        outputLatencyMs = 9.5, peakLoad = 0.12, activeVoices = 3, droppedEvents = 0,
        measuredNotes = 12, averageInputDelayMs = 4.0, maxInputDelayMs = 7.25,
    )

    private val log = mutableListOf<String>()
    private var changed = PlayerPreferences()

    private fun show(state: SettingsUiState) = compose.setContent {
        PerdeTheme(colorsOf(state.preferences.theme)) {
            SettingsContent(
                state = state,
                onBack = { log += "back" },
                onChange = { changed = it(state.preferences) },
                onReferenceTone = { log += "tone" },
                onResetMeasurements = { log += "reset" },
            )
        }
    }

    private fun screenshot(name: String) {
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    @Config(qualifiers = "tr-rTR-w891dp-h1250dp-xhdpi")
    fun showsTheMeasuredLatency() {
        show(SettingsUiState(PlayerPreferences(a4Hz = 442), report))
        compose.onNodeWithText("13,5 ms").assertExists()
        compose.onNodeWithText("442 Hz").assertExists()
        screenshot("settings-tr")
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
    fun saysSoWhenNothingWasMeasuredYet() {
        show(SettingsUiState(report = report.copy(measuredNotes = 0, outputLatencyMs = null)))
        compose.onNodeWithText("Touch to output").performScrollTo()
        compose.onNodeWithText("0.0 ms", substring = true).assertDoesNotExist()
        assertEquals(null, report.copy(measuredNotes = 0).totalLatencyMs)
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
    fun doesNotClaimTheOutputIsClosedBeforeTheFirstReading() {
        show(SettingsUiState(report = null))
        compose.onNodeWithText("The sound output is closed right now.").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
    fun choicesAreReported() {
        show(SettingsUiState(PlayerPreferences(a4Hz = 442), report))
        compose.onNodeWithText("Night City").performScrollTo().performClick()
        assertEquals(ThemeId.NeonNight, changed.theme)
        compose.onNodeWithText("Reduce motion").performScrollTo().performClick()
        assertEquals(true, changed.reduceMotion)
        compose.onNodeWithText("Firm").performScrollTo().performClick()
        assertEquals(TouchCurve.Firm, changed.touchCurve)
        compose.onNodeWithText("Back to 440 Hz").performScrollTo().performClick()
        assertEquals(440, changed.a4Hz)
        compose.onNodeWithText("Play A").performClick()
        assertEquals(listOf("tone"), log)
    }

    @Test
    @Config(qualifiers = "en-rUS-w891dp-h411dp-xhdpi")
    fun theSoundLibrariesAreCredited() {
        show(SettingsUiState())
        compose.onNodeWithText("Alexander Holm, CC BY 3.0", substring = true).performScrollTo().assertExists()
    }

    @Test
    @Config(qualifiers = "ru-rRU-$SCREEN")
    fun russian() = language(Language.Turkmen, "Как на телефоне", "settings-ru")

    @Test
    @Config(qualifiers = "tk-rTM-$SCREEN")
    fun turkmen() = language(Language.Russian, "Telefondaky ýaly", "settings-tk")

    private fun language(other: Language, asPhone: String, name: String) {
        val chosen = mutableListOf<Language?>()
        compose.setContent {
            PerdeTheme(colorsOf(ThemeId.Aurora)) {
                SettingsContent(SettingsUiState(report = report), {}, {}, {}, {}, language = Language.English, onLanguage = { chosen += it })
            }
        }
        screenshot(name)
        compose.onNodeWithText(other.ownName).performClick()
        compose.onNodeWithText(asPhone).performClick()
        assertEquals(listOf(other, null), chosen)
    }

    private companion object {
        const val SCREEN = "w891dp-h1250dp-xhdpi"
    }
}
