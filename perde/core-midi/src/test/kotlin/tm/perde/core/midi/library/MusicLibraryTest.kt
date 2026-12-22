package tm.perde.core.midi.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
import tm.perde.core.midi.MidiFile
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

    @Test
    fun favouritesAndThePracticeDiaryAreKept() = runTest {
        val library = MusicLibrary(database.dao(), folder.root)
        library.markOpened("a", 77)
        library.setFavorite("a", true)
        library.markOpened("a", 99)
        assertEquals(SongMark("a", true, 99), library.marks.first().getValue("a"))
        library.addPractice(100, 40)
        library.addPractice(100, 25)
        library.addPractice(99, 5)
        assertEquals(listOf(PracticeDay(99, 5), PracticeDay(100, 65)), library.practice.first())
    }

    @Test
    fun aBackupBringsEverythingBackAndNothingTwice() = runTest {
        val library = MusicLibrary(database.dao(), folder.newFolder("old"))
        library.add(ItemKind.Import, song, 1).let { library.delete(it) } // so that numbers differ later
        val take = library.add(ItemKind.Recording, song, createdAt = 5)
        val id = MusicLibrary.songId(take)
        library.record(BestScore("$id~easy", 500, 2, 80))
        library.record(BestScore("fur_elise", 900, 3, 95))
        library.setFavorite(id, true)
        library.addPractice(100, 300)
        val file = ByteArrayOutputStream().also { library.backUp(it) }.toByteArray()

        assertEquals("already here", 0, library.restore(file.inputStream()))
        assertEquals(1, library.items.first().size)

        val other = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), LibraryDatabase::class.java,
        ).build()
        try {
            val fresh = MusicLibrary(other.dao(), folder.newFolder("new"))
            fresh.addPractice(100, 20)
            assertEquals(1, fresh.restore(file.inputStream()))
            val item = fresh.items.first().single()
            assertEquals("Take 1", item.title)
            assertEquals(ItemKind.Recording, item.kind)
            assertEquals(listOf(60), fresh.load(item.id)!!.second.notes.map { it.note })
            val newId = MusicLibrary.songId(item)
            assertTrue(newId != id)
            assertEquals(setOf("$newId~easy", "fur_elise"), fresh.scores.first().keys)
            assertTrue(fresh.marks.first().getValue(newId).favorite)
            assertEquals(listOf(PracticeDay(100, 300)), fresh.practice.first())
            assertNull(fresh.restore("not a backup".byteInputStream()))
        } finally {
            other.close()
        }
    }

    @Test
    fun aBackupCannotWriteOutsideItsFolder() = runTest {
        val root = folder.newFolder("safe")
        val library = MusicLibrary(database.dao(), File(root, "library"))
        val evil = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("perde.json"))
                zip.write("""{"format":1,"items":[{"file":"../evil.mid","title":"x"}]}""".toByteArray())
                zip.putNextEntry(ZipEntry("../evil.mid"))
                zip.write(MidiFile.write(song))
            }
        }.toByteArray()
        assertEquals(0, library.restore(evil.inputStream()))
        assertFalse(File(root, "evil.mid").exists())
    }

    @Test
    fun songsOfTheFirstVersionSurviveTheUpdate() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val path = context.getDatabasePath("old.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL(
                "CREATE TABLE `items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                    "`fileName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `noteCount` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE TABLE `scores` (`songId` TEXT NOT NULL, `score` INTEGER NOT NULL, `stars` INTEGER NOT NULL, " +
                    "`accuracy` INTEGER NOT NULL, PRIMARY KEY(`songId`))",
            )
            db.execSQL("INSERT INTO items VALUES (4, 'Recording', 'Akşam', 'a.mid', 9, 500, 3)")
            db.execSQL("INSERT INTO scores VALUES ('fur_elise', 900, 3, 95)")
            db.version = 1
        }
        val updated = Room.databaseBuilder(context, LibraryDatabase::class.java, "old.db")
            .addMigrations(ADD_MARKS_AND_PRACTICE).build()
        try {
            val library = MusicLibrary(updated.dao(), folder.root)
            assertEquals("Akşam", library.items.first().single().title)
            assertEquals(3, library.scores.first().getValue("fur_elise").stars)
            library.setFavorite("fur_elise", true)
            library.addPractice(1, 2)
        } finally {
            updated.close()
        }
    }
}
