package tm.perde.core.midi.library

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tm.perde.core.midi.MidiFile
import tm.perde.core.midi.Song

/** Recordings, imported MIDI files and best scores, all on the device. */
@Singleton
class MusicLibrary internal constructor(private val dao: LibraryDao, private val folder: File) {

    @Inject
    internal constructor(database: LibraryDatabase, @ApplicationContext context: Context) :
        this(database.dao(), File(context.filesDir, "library"))

    val items: Flow<List<LibraryItem>> = dao.items()
    val scores: Flow<Map<String, BestScore>> = dao.scores().map { all -> all.associateBy { it.songId } }

    suspend fun add(kind: ItemKind, song: Song, createdAt: Long): LibraryItem =
        withContext(Dispatchers.IO) {
            folder.mkdirs()
            val name = "${UUID.randomUUID()}.mid"
            File(folder, name).writeBytes(MidiFile.write(song))
            val item = LibraryItem(
                kind = kind,
                title = song.title,
                fileName = name,
                createdAt = createdAt,
                durationMs = song.duration / 1000,
                noteCount = song.notes.size,
            )
            item.copy(id = dao.insert(item))
        }

    suspend fun load(id: Long): Pair<LibraryItem, Song>? = withContext(Dispatchers.IO) {
        val item = dao.item(id) ?: return@withContext null
        val file = File(folder, item.fileName)
        if (!file.exists()) return@withContext null
        item to MidiFile.read(file.readBytes(), item.title)
    }

    suspend fun rename(id: Long, title: String) = dao.rename(id, title)

    suspend fun delete(item: LibraryItem) = withContext(Dispatchers.IO) {
        dao.delete(item.id)
        dao.deleteScore(songId(item))
        File(folder, item.fileName).delete()
        Unit
    }

    /** Keeps the better of the two results and returns whether this one is a new best. */
    suspend fun record(score: BestScore): Boolean {
        val old = dao.score(score.songId)
        if (old != null && old.score >= score.score && old.stars >= score.stars) return false
        dao.upsert(
            score.copy(
                score = maxOf(score.score, old?.score ?: 0),
                stars = maxOf(score.stars, old?.stars ?: 0),
                accuracy = maxOf(score.accuracy, old?.accuracy ?: 0),
            ),
        )
        return old == null || score.score > old.score
    }

    companion object {
        private const val PREFIX = "library:"

        fun songId(item: LibraryItem) = "$PREFIX${item.id}"

        /** The library id inside a song id, or null if it names a built-in song. */
        fun libraryId(songId: String): Long? =
            if (songId.startsWith(PREFIX)) songId.removePrefix(PREFIX).toLongOrNull() else null
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object LibraryModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): LibraryDatabase =
        Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db").build()
}
