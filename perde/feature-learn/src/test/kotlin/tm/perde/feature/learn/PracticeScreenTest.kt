package tm.perde.feature.learn

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import tm.perde.core.midi.NoteNaming
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.PerdeTheme
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf
import tm.perde.feature.learn.practice.ChordKind
import tm.perde.feature.learn.practice.Exercise
import tm.perde.feature.learn.practice.ExerciseActions
import tm.perde.feature.learn.practice.ExerciseContent
import tm.perde.feature.learn.practice.ExercisePhase
import tm.perde.feature.learn.practice.ExerciseUiState
import tm.perde.feature.learn.practice.PracticeContent
import tm.perde.feature.learn.practice.PracticeSummary
import tm.perde.feature.learn.practice.PracticeUiState
import tm.perde.feature.learn.practice.Question
import tm.perde.feature.learn.practice.Quiz

private const val PHONE = "w891dp-h411dp-xhdpi"

@RunWith(AndroidJUnit4::class)
class PracticeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val stage = StageState()
    private val log = mutableListOf<String>()

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val busy = PracticeUiState(
        PracticeSummary(11 * 60L, 5, listOf(0, 12, 20, 0, 0, 31, 8, 0, 15, 18, 22, 9, 26, 11), 37_800),
        goalMinutes = 15,
        today = 20_810,
        stars = mapOf(Exercise.Echo to 2, Exercise.Reading to 3, Exercise.Chords to 1),
        calm = true,
    )

    private fun practice(state: PracticeUiState, theme: ThemeId = ThemeId.ConcertHall) = compose.setContent {
        PerdeTheme(colorsOf(theme)) { PracticeContent(state, { log += "back" }, { log += it.name }, { log += "goal $it" }) }
    }

    private fun exercise(ui: ExerciseUiState, theme: ThemeId) = compose.setContent {
        PerdeTheme(colorsOf(theme)) {
            ExerciseContent(
                ui, stage, Quiz(ui.exercise, ui.level).keys, FakeAudio(), PlayerPreferences(naming = NoteNaming.Solfege),
                ExerciseActions(answer = { log += "answer $it" }, next = { log += "next" }, listen = { log += "listen" }),
            )
        }
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun diaryAndExercises() {
        practice(busy)
        screenshot("practice-tr")
        compose.onNodeWithText("Nota okuma").performClick()
        compose.onNodeWithContentDescription("Hedefi artır").performScrollTo().performClick()
        assertEquals(listOf("Reading", "goal 20"), log)
        compose.onNodeWithContentDescription("Bugün 15 dakikanın 11 dakikası çalındı").assertExists()
    }

    @Test
    @Config(qualifiers = "ru-rRU-w640dp-h360dp-xhdpi")
    fun diaryOnASmallRussianPhone() {
        practice(busy, ThemeId.MinimalWhite)
        screenshot("practice-ru-small")
        compose.onNodeWithText("дней подряд").assertExists()
        compose.onNodeWithText("Аккорды на слух").performScrollTo().performClick()
        assertEquals(listOf("Chords"), log)
    }

    @Test
    @Config(qualifiers = "tk-rTM-$PHONE")
    fun chordsInTurkmen() {
        val kinds = ChordKind.entries
        val notes = ChordKind.Seventh.above.map { 60 + it }
        exercise(
            ExerciseUiState(
                Exercise.Chords, ExercisePhase.Wrong, level = 3, round = 4, score = 3,
                question = Question(listOf(notes), ChordKind.Seventh.ordinal, kinds.map { it.ordinal }),
                given = ChordKind.Minor.ordinal,
            ),
            ThemeId.Aurora,
        )
        screenshot("exercise-chords-tk")
        compose.onNodeWithText("Indiki").performScrollTo().performClick()
        assertEquals(listOf("next"), log)
        compose.onNodeWithText("✓ Septakkord (7)").assertExists()
        compose.onNodeWithText("✗ Minor").assertExists()
    }

    @Test
    @Config(qualifiers = "ru-rRU-$PHONE")
    fun intervalsInRussian() {
        exercise(
            ExerciseUiState(
                Exercise.Intervals, ExercisePhase.Answering, level = 3, round = 2,
                question = Question(listOf(listOf(60), listOf(67)), 7, (1..12).toList()),
            ),
            ThemeId.Cosmic,
        )
        screenshot("exercise-intervals-ru")
        compose.onNodeWithText("Чистая квинта").performScrollTo().performClick()
        compose.onNodeWithText("Послушать ещё").performScrollTo().performClick()
        assertEquals(listOf("answer 7", "listen"), log)
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun readingNotes() {
        exercise(
            ExerciseUiState(Exercise.Reading, ExercisePhase.Answering, 3, 1, question = Question(emptyList(), 63, written = 63)),
            ThemeId.ClassicWood,
        )
        screenshot("exercise-reading")
        compose.onNodeWithContentDescription("Dizekte bir nota").assertExists()
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun readingNotesInTheBass() {
        exercise(
            ExerciseUiState(Exercise.Reading, ExercisePhase.Right, 2, 1, question = Question(emptyList(), 41, written = 41)),
            ThemeId.Ocean,
        )
        screenshot("exercise-reading-bass")
    }

    @Test
    @Config(qualifiers = "en-rUS-$PHONE")
    fun startAndResult() {
        exercise(ExerciseUiState(Exercise.Echo, ExercisePhase.Finished, score = 8, stars = 2, newBest = true), ThemeId.Sakura)
        screenshot("exercise-result")
        compose.onNodeWithText("Longest melody: 8").assertExists()
    }

    @Test
    @Config(qualifiers = "tr-rTR-w640dp-h360dp-xhdpi")
    fun choosingALevelOnASmallPhone() {
        exercise(ExerciseUiState(Exercise.FindNote), ThemeId.Ember)
        screenshot("exercise-setup-small")
        compose.onNodeWithText("Zor").assertExists()
    }
}
