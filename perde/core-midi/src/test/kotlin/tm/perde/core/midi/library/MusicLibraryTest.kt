package tm.perde.core.midi.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import tm.perde.core.midi.Hand
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongNote

@RunWith(AndroidJUnit4::class)
class MusicLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        LibraryDatabase::class.java,
    ).build()

    @After
    fun close() = database.close()

    private val song = Song("Take 1", listOf(SongNote(60, 0, 500_000, 0.7f, Hand.Right)))

    @Test
    fun savesLoadsRenamesAndDeletes() = runTest {
        val library = MusicLibrary(database.dao(), folder.root)
        val item = library.add(ItemKind.Recording, song, createdAt = 5)
        assertEquals(listOf(item), library.items.first())
        library.rename(item.id, "Akşam")
        val (renamed, loaded) = library.load(item.id)!!
        assertEquals("Akşam", renamed.title)
        assertEquals(listOf(60), loaded.notes.map { it.note })
        library.delete(renamed)
        assertNull(library.load(item.id))
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test
    fun onlyABetterResultCounts() = runTest {
        val library = MusicLibrary(database.dao(), folder.root)
        assertTrue(library.record(BestScore("a", 500, 2, 80)))
        assertFalse(library.record(BestScore("a", 400, 1, 70)))
        assertTrue(library.record(BestScore("a", 900, 3, 95)))
        assertEquals(BestScore("a", 900, 3, 95), library.scores.first().getValue("a"))
    }
}
