package tm.perde.feature.learn

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongText
import tm.perde.core.midi.library.MusicLibrary

/** A built-in piece. Level 1 is a first tune, 5 a real challenge. */
class CatalogSong(
    val id: String,
    private val title: String,
    private val titleTr: String,
    private val composer: String,
    val level: Int,
    val song: Song,
) {
    fun title(locale: Locale = Locale.getDefault()) = if (locale.language == "tr") titleTr else title

    fun composer(locale: Locale = Locale.getDefault()) =
        if (locale.language == "tr" && composer.startsWith("Traditional")) "Halk ezgisi" else composer
}

/** The public-domain pieces that ship with the app, arranged for it. */
@Singleton
class SongCatalog @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: MusicLibrary,
) {
    private val mutex = Mutex()
    private var cached: List<CatalogSong>? = null

    suspend fun songs(): List<CatalogSong> = mutex.withLock {
        cached ?: withContext(Dispatchers.Default) {
            context.assets.list("songs").orEmpty().sorted().map { file ->
                parse(file, context.assets.open("songs/$file").bufferedReader().use { it.readText() })
            }.sortedBy { it.level }
        }.also { cached = it }
    }

    /** Opens a built-in piece, a recording or an import by its song id. */
    suspend fun open(id: String): Pair<String, Song>? {
        MusicLibrary.libraryId(id)?.let { number ->
            return library.load(number)?.let { (item, song) -> item.title to song }
        }
        return songs().firstOrNull { it.id == id }?.let { it.title() to it.song }
    }

    companion object {
        fun parse(file: String, text: String): CatalogSong {
            val entry = SongText.parse(text)
            return CatalogSong(
                id = file.removeSuffix(".txt").substringAfter('_'),
                title = entry.fields.getValue("title"),
                titleTr = entry.fields.getValue("titleTr"),
                composer = entry.fields.getValue("composer"),
                level = entry.fields.getValue("level").toInt(),
                song = entry.song,
            )
        }
    }
}
