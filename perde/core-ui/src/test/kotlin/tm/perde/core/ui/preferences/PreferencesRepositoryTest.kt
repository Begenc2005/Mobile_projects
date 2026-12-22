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
import tm.perde.core.midi.NoteNaming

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
    }

    @Test
    fun `choices are stored and tuning stays in range`() = runTest {
        val repository = repository()
        repository.setNaming(NoteNaming.Off)
        repository.setTouchCurve(TouchCurve.Firm)
        repository.setA4(442)
        assertEquals(
            PlayerPreferences(NoteNaming.Off, 442, TouchCurve.Firm),
            repository.preferences.first(),
        )
        repository.setA4(900)
        assertEquals(PlayerPreferences.MAX_A4, repository.preferences.first().a4Hz)
    }
}
