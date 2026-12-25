package tm.perde.core.midi.library

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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

    val marks: Flow<Map<String, SongMark>> = dao.marks().map { all -> all.associateBy { it.songId } }
    val practice: Flow<List<PracticeDay>> = dao.practice()

    private val writing = Mutex()

    suspend fun setFavorite(songId: String, favorite: Boolean) = writing.withLock {
        dao.upsert((dao.mark(songId) ?: SongMark(songId)).copy(favorite = favorite))
    }

    suspend fun markOpened(songId: String, at: Long) = writing.withLock {
        dao.upsert((dao.mark(songId) ?: SongMark(songId)).copy(openedAt = at))
    }

    suspend fun addPractice(day: Long, seconds: Long) = writing.withLock {
        dao.upsert(PracticeDay(day, (dao.practiceOn(day)?.seconds ?: 0) + seconds))
    }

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
        dao.deleteScore(songId(item) + "~easy")
        dao.deleteMark(songId(item))
        File(folder, item.fileName).delete()
        Unit
    }

    /**
     * Writes recordings, imports, scores, favourites and the diary into one file. A new phone or a
     * fresh install takes it back with [restore].
     */
    suspend fun backUp(out: OutputStream) = withContext(Dispatchers.IO) {
        val items = dao.items().first()
        val contents = JSONObject()
            .put("format", BACKUP_FORMAT)
            .put(
                "items",
                items.toJson {
                    put("file", it.fileName).put("kind", it.kind.name).put("title", it.title)
                        .put("createdAt", it.createdAt).put("id", it.id)
                },
            )
            .put(
                "scores",
                dao.scores().first().toJson {
                    put("song", it.songId).put("score", it.score).put("stars", it.stars).put("accuracy", it.accuracy)
                },
            )
            .put(
                "marks",
                dao.marks().first().toJson {
                    put("song", it.songId).put("favorite", it.favorite).put("openedAt", it.openedAt)
                },
            )
            .put("practice", dao.practice().first().toJson { put("day", it.day).put("seconds", it.seconds) })
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_INDEX))
            zip.write(contents.toString().toByteArray())
            zip.closeEntry()
            for (item in items) {
                val file = File(folder, item.fileName)
                if (!file.exists()) continue
                zip.putNextEntry(ZipEntry(item.fileName))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Adds what a backup holds to what is already here; nothing gets lost or doubled. Returns the
     * number of songs that were added, or null if the file is not a backup.
     */
    suspend fun restore(input: InputStream): Int? = withContext(Dispatchers.IO) {
        val files = HashMap<String, ByteArray>()
        val contents = runCatching {
            ZipInputStream(input).use { zip ->
                var total = 0L
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(16_384)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= BACKUP_LIMIT)
                        bytes.write(buffer, 0, n)
                    }
                    files[entry.name] = bytes.toByteArray()
                }
            }
            JSONObject(files.getValue(BACKUP_INDEX).decodeToString()).also { require(it.getInt("format") == BACKUP_FORMAT) }
        }.getOrNull() ?: return@withContext null

        val here = dao.items().first().associateBy { it.fileName }
        // A restored song gets a new number, and its score and star have to follow it.
        val renumbered = HashMap<String, String>()
        var added = 0
        folder.mkdirs()
        for (o in contents.objects("items")) {
            val name = o.optString("file")
            val old = here[name]
            val item = if (old != null) old else {
                // The name becomes a path, so only names this app would have given are taken.
                if (!name.matches(FILE_NAME)) continue
                val bytes = files[name] ?: continue
                val song = runCatching { MidiFile.read(bytes, "") }.getOrNull()?.takeIf { it.notes.isNotEmpty() } ?: continue
                File(folder, name).writeBytes(bytes)
                val fresh = LibraryItem(
                    kind = ItemKind.entries.firstOrNull { it.name == o.optString("kind") } ?: ItemKind.Import,
                    title = o.optString("title").take(200).ifEmpty { "MIDI" },
                    fileName = name,
                    createdAt = o.optLong("createdAt"),
                    durationMs = song.duration / 1000,
                    noteCount = song.notes.size,
                )
                added++
                fresh.copy(id = dao.insert(fresh))
            }
            renumbered["$PREFIX${o.optLong("id")}"] = songId(item)
        }
        fun songOf(o: JSONObject): String? {
            val id = o.optString("song")
            // "~easy" and the like stay attached to the new number.
            val base = id.substringBefore('~')
            return if (base.startsWith(PREFIX)) renumbered[base]?.plus(id.removePrefix(base)) else id.ifEmpty { null }
        }
        for (o in contents.objects("scores")) {
            record(BestScore(songOf(o) ?: continue, o.optInt("score"), o.optInt("stars").coerceIn(0, 3), o.optInt("accuracy")))
        }
        writing.withLock {
            for (o in contents.objects("marks")) {
                val id = songOf(o) ?: continue
                val old = dao.mark(id) ?: SongMark(id)
                dao.upsert(SongMark(id, old.favorite || o.optBoolean("favorite"), maxOf(old.openedAt, o.optLong("openedAt"))))
            }
            for (o in contents.objects("practice")) {
                val day = PracticeDay(o.optLong("day"), o.optLong("seconds").coerceIn(0, 86_400))
                dao.upsert(day.copy(seconds = maxOf(day.seconds, dao.practiceOn(day.day)?.seconds ?: 0)))
            }
        }
        added
    }

    private inline fun <T> List<T>.toJson(fill: JSONObject.(T) -> Unit) =
        JSONArray().also { array -> for (x in this) array.put(JSONObject().apply { fill(x) }) }

    private fun JSONObject.objects(name: String): List<JSONObject> {
        val array = optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull(array::optJSONObject)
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
        private const val BACKUP_FORMAT = 1
        private const val BACKUP_INDEX = "perde.json"
        private const val BACKUP_LIMIT = 64L * 1024 * 1024
        private val FILE_NAME = Regex("[0-9a-fA-F-]{8,40}\\.mid")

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
        Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
            .addMigrations(ADD_MARKS_AND_PRACTICE)
            .build()
}
