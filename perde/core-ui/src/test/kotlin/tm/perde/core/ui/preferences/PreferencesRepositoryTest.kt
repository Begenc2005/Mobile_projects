package tm.perde.core.ui.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tm.perde.core.audio.Groove
import tm.perde.core.audio.InstrumentId
import tm.perde.core.audio.ReverbSpace
import tm.perde.core.audio.SoundSettings
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.OneFingerChord
import tm.perde.core.midi.Scale
import tm.perde.core.ui.theme.ThemeId

class PreferencesRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val originalLocale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(originalLocale)

    private fun kotlinx.coroutines.test.TestScope.repository() = PreferencesRepository(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { folder.root.resolve("test.preferences_pb") },
        ),
    )

    @Test
    fun `labels default to the naming of the device language`() = runTest {
        val repository = repository()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        assertEquals(NoteNaming.Solfege, repository.preferences.first().naming)
        Locale.setDefault(Locale.US)
        assertEquals(NoteNaming.Letters, repository.preferences.first().naming)
        // Changing something else does not settle the question of names.
        repository.update { it.copy(bpm = 77) }
        Locale.setDefault(Locale.forLanguageTag("ru"))
        assertEquals(NoteNaming.Solfege, repository.preferences.first().naming)
    }

    @Test
    fun `choices are stored and tuning stays in range`() = runTest {
        val repository = repository()
        val wanted = PlayerPreferences(
            NoteNaming.Off, 442, TouchCurve.Firm, ThemeId.Cosmic, InstrumentId.Strings, InstrumentId.Harp,
            SoundSettings(ReverbSpace.Room, 0.5f, 0.1f, 0.2f, 0.4f, 0.35f, 0.9f, 1f, -2f, 3f, 0.3f, 0.4f, 6f, 0.5f, 0.8f),
            KeyboardLayout.Duet, -5, sustainOn = false, reduceMotion = true, bpm = 120, beatsPerBar = 3,
            groove = Groove.Bossa, drumLevel = 0.25f, scale = Scale.Hijaz, scaleRoot = 9, scaleOnly = true,
            chord = OneFingerChord.Fitting, vibrate = true, dailyGoal = 40,
        )
        repository.update { wanted }
        assertEquals(wanted, repository.preferences.first())
        repository.update { it.copy(a4Hz = 900) }
        assertEquals(PlayerPreferences.MAX_A4, repository.preferences.first().a4Hz)
        repository.update { it.copy(scale = null, chord = null) }
        assertEquals(null, repository.preferences.first().tonality)
        assertEquals(null, repository.preferences.first().chord)
    }
}
