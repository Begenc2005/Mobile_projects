package tm.perde.feature.piano

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.Groove
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.Pedal
import tm.perde.core.midi.Chord
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.OneFingerChord
import tm.perde.core.midi.Scale
import tm.perde.core.midi.Tonality
import tm.perde.core.midi.isBlackKey
import tm.perde.core.ui.components.LocalStillAt
import tm.perde.core.ui.preferences.KeyboardLayout
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.PerdeTheme
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf

private const val PHONE = "w891dp-h411dp-xhdpi"

@RunWith(AndroidJUnit4::class)
class PlayScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val stage = StageState().apply { worker = Executor(Runnable::run) }

    /** Behaves like the real audio layer: everything played comes back to the stage. */
    private inner class Sink : NoteSink {
        val sounding = mutableSetOf<Int>()
        val played = mutableListOf<Int>()

        override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
            sounding += note
            played += note
            stage.noteOn(note, velocity)
        }

        override fun noteOff(note: Int) {
            sounding -= note
            stage.noteOff(note)
        }
    }

    private val sink = Sink()

    private fun show(state: PlayUiState, actions: PlayActions = PlayActions(), panel: Panel? = null) =
        compose.setContent {
            PerdeTheme(colorsOf(state.preferences.theme)) {
                PlayContent(state, stage, sink, { 1 }, actions, panel)
            }
        }

    /** Lets light and particles unfold as they would after a moment of playing. */
    private fun animate(seconds: Float, loudness: Float = 0.14f) {
        repeat((seconds * 60).toInt()) { stage.step(1 / 60f, loudness) }
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val turkish = PlayerPreferences(naming = NoteNaming.Solfege)
    private val running = PlayUiState(turkish, audio = AudioState.Running)

    private fun arpeggio() {
        compose.onRoot().captureToImage() // the first picture tells the smoke where the keys are
        for ((i, note) in listOf(48, 55, 60, 64, 67, 72, 76, 79).withIndex()) {
            stage.noteOn(note, 0.5f + 0.06f * i)
            animate(0.16f)
            if (i % 2 == 0) stage.noteOff(note)
        }
        animate(0.1f)
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun concertHallWhilePlaying() {
        show(running.copy(chord = Chord(0, "maj7", null), pedals = setOf(Pedal.Sustain)))
        arpeggio()
        screenshot("play-concert-hall")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun aurora() = theme(ThemeId.Aurora)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun cosmic() = theme(ThemeId.Cosmic)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun ocean() = theme(ThemeId.Ocean)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun sakura() = theme(ThemeId.Sakura)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun ember() = theme(ThemeId.Ember)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun neonNight() = theme(ThemeId.NeonNight)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun classicWood() = theme(ThemeId.ClassicWood)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun rainyWindow() = theme(ThemeId.RainyWindow)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun karakum() = theme(ThemeId.Karakum)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun enchantedForest() = theme(ThemeId.EnchantedForest)

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun minimalWhite() = theme(ThemeId.MinimalWhite)

    private fun theme(id: ThemeId, suffix: String = "") {
        show(running.copy(preferences = turkish.copy(theme = id), chord = Chord(9, "m7", null)))
        arpeggio()
        screenshot("play-$id$suffix")
    }

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun concertHallWithoutShaders() = theme(ThemeId.ConcertHall, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun auroraWithoutShaders() = theme(ThemeId.Aurora, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun cosmicWithoutShaders() = theme(ThemeId.Cosmic, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun oceanWithoutShaders() = theme(ThemeId.Ocean, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun sakuraWithoutShaders() = theme(ThemeId.Sakura, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun emberWithoutShaders() = theme(ThemeId.Ember, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun neonNightWithoutShaders() = theme(ThemeId.NeonNight, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun classicWoodWithoutShaders() = theme(ThemeId.ClassicWood, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun rainyWindowWithoutShaders() = theme(ThemeId.RainyWindow, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun karakumWithoutShaders() = theme(ThemeId.Karakum, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun enchantedForestWithoutShaders() = theme(ThemeId.EnchantedForest, "-painted")

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS-$PHONE")
    fun minimalWhiteWithoutShaders() = theme(ThemeId.MinimalWhite, "-painted")

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun tenFingersAreTenNotes() {
        show(running)
        val keyboard = compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
        keyboard.performTouchInput {
            for (finger in 0 until 10) down(finger, Offset(width * (finger + 0.5f) / 10.5f, height * 0.85f))
        }
        assertEquals(10, sink.sounding.size)
        keyboard.performTouchInput { for (finger in 0 until 10) up(finger) }
        assertTrue(sink.sounding.isEmpty())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun fastGlissandoSkipsNoWhiteKey() {
        show(running)
        val keyboard = compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
        // ui-test passes batched samples on without converting them from node to root coordinates.
        val origin = keyboard.fetchSemanticsNode().positionInRoot
        keyboard.performTouchInput {
            down(Offset(5f, height * 0.9f))
            // Batched samples, the way a real panel reports a fast swipe.
            val times = (1L..80L).map { it - 81 }
            val points = (1..80).map { origin + Offset(5f + (width - 10f) * it / 81f, height * 0.9f) }
            updatePointerTo(0, Offset(width - 5f, height * 0.9f))
            moveWithHistoryMultiPointer(times, listOf(points), delayMillis = 81)
            up()
        }
        val whites = (sink.played.min()..sink.played.max()).filterNot(::isBlackKey)
        assertEquals(whites, sink.played)
        assertTrue(whites.size >= 17)
        assertTrue(sink.sounding.isEmpty())
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun draggingTheStageMovesTheKeyboardButPlaysNothing() {
        show(running)
        val before = compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
            .fetchSemanticsNode().config.toString()
        compose.onRoot().performTouchInput {
            down(Offset(width * 0.7f, height * 0.3f))
            moveTo(Offset(width * 0.3f, height * 0.3f))
            up()
        }
        val after = compose.onNodeWithContentDescription("Piyano klavyesi", substring = true)
            .fetchSemanticsNode().config.toString()
        assertTrue(before != after)
        assertTrue(sink.played.isEmpty())
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun aDuetHasTwoKeyboardsAndTheFarOneIsTurnedAround() {
        show(running.copy(preferences = turkish.copy(layout = KeyboardLayout.Duet)))
        val keyboards = compose.onAllNodesWithContentDescription("Piyano klavyesi", substring = true)
        // Seen from the near side, the far player's lowest key is on the right.
        keyboards[0].performTouchInput { down(Offset(width * 0.02f, height * 0.9f)) }
        val left = sink.played.last()
        keyboards[0].performTouchInput { moveTo(Offset(width * 0.98f, height * 0.9f)) }
        assertTrue(sink.played.last() < left)
        animate(0.2f)
        screenshot("play-duet")
        keyboards[0].performTouchInput { up() }
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun doubleKeyboard() {
        show(running.copy(preferences = turkish.copy(layout = KeyboardLayout.Double)))
        arpeggio()
        screenshot("play-double")
    }

    @Test
    @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
    fun tabletWithInterruptedSound() {
        show(PlayUiState(audio = AudioState.Interrupted, loading = 0.6f))
        screenshot("play-tablet")
        compose.onNodeWithText("Another app is using the sound", substring = true).assertExists()
        compose.onNodeWithText("Sostenuto").assertExists()
    }

    @Test
    @Config(qualifiers = "tr-rTR-w640dp-h360dp-xhdpi")
    fun smallPhoneControlsWork() {
        val log = mutableListOf<String>()
        show(
            running,
            PlayActions(
                openSongs = { log += "songs" },
                setPedal = { pedal, down -> log += "$pedal $down" },
                toggleRecording = { log += "record" },
            ),
        )
        compose.onNodeWithText("Şarkılar").performClick()
        compose.onNodeWithText("Uzatma").performClick()
        compose.onNodeWithContentDescription("Kaydet").performClick()
        assertEquals(listOf("songs", "Sustain true", "record"), log)
        screenshot("play-small-phone")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun theSustainLevelCanBeSetAndPressesThePedal() {
        var saved = PlayerPreferences()
        val heard = mutableListOf<Float>()
        val pedals = mutableListOf<Boolean>()
        show(
            running,
            PlayActions(
                change = { saved = it(saved) },
                preview = { heard += it.sustain },
                setPedal = { pedal, down -> if (pedal == Pedal.Sustain) pedals += down },
            ),
        )
        val slider = compose.onNodeWithContentDescription("Uzatma seviyesi")
        slider.performTouchInput {
            down(Offset(width * 0.7f, height / 2f))
            moveTo(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width * 0.25f, height / 2f))
            up()
        }
        compose.waitForIdle()
        assertTrue("$heard", heard.size >= 2 && heard.last() < 0.35f)
        assertEquals(heard.last(), saved.sound.sustain, 0.001f)
        assertEquals("a pedal that is up goes down with the slider", true, pedals.first())
        assertTrue("the keys must stay silent", sink.played.isEmpty())
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun choosingATheme() {
        var chosen = PlayerPreferences()
        compose.setContent {
            PerdeTheme(colorsOf(ThemeId.ConcertHall)) {
                CompositionLocalProvider(LocalStillAt provides 1f) {
                    PlayContent(running, stage, sink, { 1 }, PlayActions(change = { chosen = it(chosen) }))
                }
            }
        }
        compose.onNodeWithContentDescription("Temalar").performClick()
        compose.waitForIdle()
        screenshot("panel-themes")
        compose.onNodeWithText("Denizin Altı").performScrollTo().performClick()
        assertEquals(ThemeId.Ocean, chosen.theme)
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun aNewThemeShowsThroughTheOpeningIris() {
        var state by mutableStateOf(running)
        compose.setContent {
            PerdeTheme(colorsOf(state.preferences.theme)) { PlayContent(state, stage, sink, { 1 }, PlayActions()) }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            state = running.copy(preferences = turkish.copy(theme = ThemeId.Ocean))
            Snapshot.sendApplyNotifications()
        }
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        screenshot("theme-iris")
        val y = picture.height * 28 / 100
        val lacquer = colorsOf(ThemeId.Ocean).lacquer.toArgb()
        assertEquals("still closed at the edge", lacquer, picture.getPixel(picture.width / 100, y))
        assertTrue("open in the middle", picture.getPixel(picture.width / 2, y) != lacquer)
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun choosingAnInstrument() {
        var chosen = PlayerPreferences()
        show(running, PlayActions(change = { chosen = it(chosen) }))
        compose.onNodeWithText("Konser Piyanosu").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Keçe Piyano").performScrollTo().performClick()
        assertEquals(InstrumentId.Felt, chosen.instrument)
        compose.onNodeWithText("Tuşlular").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Klavsen").performScrollTo().performClick()
        assertEquals(InstrumentId.Harpsichord, chosen.instrument)
        // The second place takes another instrument and leaves the first alone.
        compose.onNodeWithText("İkinci ses").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Arp").performScrollTo().performClick()
        assertEquals(InstrumentId.Harpsichord, chosen.instrument)
        assertEquals(InstrumentId.Harp, chosen.layer)
        compose.onNodeWithText("İkinci ses").performScrollTo()
        screenshot("panel-instruments")
        compose.onNodeWithText("Hazır sesler").performScrollTo()
        compose.onNodeWithText("Rüya").performScrollTo().performClick()
        assertEquals(SoundPreset.Dream.instrument, chosen.instrument)
        assertEquals(SoundPreset.Dream.layer, chosen.layer)
        assertEquals(true, SoundPreset.Dream.matches(chosen))
        screenshot("panel-presets")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun soundPanel() {
        show(running, panel = Panel.Sound)
        screenshot("panel-sound")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun rhythmPanel() {
        show(running.copy(metronome = true, preferences = turkish.copy(groove = Groove.Bossa)), panel = Panel.Rhythm)
        screenshot("panel-rhythm")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun keyboardPanel() {
        show(running, panel = Panel.Keyboard)
        screenshot("panel-keyboard")
    }

    @Test
    @Config(qualifiers = "ru-rRU-$PHONE")
    fun helpersInRussian() {
        var saved = turkish
        show(
            running.copy(preferences = turkish.copy(scale = Scale.Major, scaleRoot = 7)),
            PlayActions(change = { saved = it(saved) }),
            Panel.Helpers,
        )
        screenshot("panel-helpers-ru")
        compose.onNodeWithText("Хиджаз").performScrollTo().performClick()
        assertEquals(Scale.Hijaz, saved.scale)
        compose.onNodeWithText("По гамме").performScrollTo().performClick()
        assertEquals(OneFingerChord.Fitting, saved.chord)
        screenshot("panel-helpers-ru-2")
    }

    @Test
    @Config(qualifiers = "tk-rTM-$PHONE")
    fun theScaleIsMarkedOnTheKeysAndTheLooperRuns() {
        val log = mutableListOf<String>()
        stage.guide = Tonality(9, Scale.Hijaz)
        val state = running.copy(
            preferences = turkish.copy(scale = Scale.Hijaz, scaleRoot = 9, theme = ThemeId.NeonNight),
            loop = LoopState(LoopPhase.Playing, 3),
            metronome = true,
        )
        compose.setContent {
            PerdeTheme(colorsOf(state.preferences.theme)) {
                PlayContent(
                    state, stage, sink, { 2 },
                    PlayActions(loopButton = { log += "button" }, undoLoop = { log += "undo" }, openLooper = { log += "open $it" }),
                    loopProgress = { 0.62f },
                )
            }
        }
        arpeggio()
        screenshot("play-looper-tk")
        compose.onNodeWithContentDescription("Täze gat goş").performClick()
        compose.onNodeWithContentDescription("Soňky gaty aýyr").performClick()
        compose.onNodeWithContentDescription("Gaýtalaýjyny ýap").performClick()
        assertEquals(listOf("button", "undo", "open false"), log)
    }

    @Test
    @Config(qualifiers = "ru-rRU-w640dp-h360dp-xhdpi")
    fun nothingFallsOffASmallScreenInRussian() {
        val log = mutableListOf<String>()
        show(
            running.copy(loop = LoopState(LoopPhase.Overdubbing, 2), loading = 0.5f),
            PlayActions(openSettings = { log += "settings" }, openPractice = { log += "practice" }),
        )
        compose.onNodeWithContentDescription("Настройки").performClick()
        compose.onNodeWithContentDescription("Занятия").performClick()
        assertEquals(listOf("settings", "practice"), log)
        screenshot("play-small-ru")
    }

    @Test
    @Config(sdk = [26], qualifiers = "en-rUS-w866dp-h387dp-xxhdpi")
    fun choosingAGrooveStartsTheDrummer() {
        val log = mutableListOf<String>()
        var saved = PlayerPreferences()
        show(running, PlayActions(change = { saved = it(saved) }, toggleMetronome = { log += "start" }))
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Rhythm").performClick()
        compose.mainClock.advanceTimeBy(700)
        screenshot("panel-rhythm-android-8")
        compose.onNodeWithText("Rock").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(Groove.Rock, saved.groove)
        assertEquals(listOf("start"), log)
    }

    @Test
    @Config(qualifiers = "en-rUS-w866dp-h387dp-xhdpi")
    fun turningThePhoneKeepsTheSizeOfTheKeys() {
        var width by mutableStateOf(387.dp)
        compose.setContent {
            PerdeTheme { Box(Modifier.width(width)) { PlayContent(PlayUiState(audio = AudioState.Running), stage, sink, { 1 }, PlayActions()) } }
        }
        fun keys(): Int {
            sink.played.clear()
            compose.onNodeWithContentDescription("Piano keyboard", substring = true).performTouchInput {
                down(Offset(2f, height * 0.9f))
                up()
                down(Offset(this.width - 2f, height * 0.9f))
                up()
            }
            return (sink.played.first()..sink.played.last()).count { !isBlackKey(it) }
        }
        assertEquals(8f, keys().toFloat(), 1f)
        width = 866.dp
        compose.waitForIdle()
        assertEquals(17.5f, keys().toFloat(), 1.5f)
        assertTrue(60 in sink.played.first()..sink.played.last())
    }
}
