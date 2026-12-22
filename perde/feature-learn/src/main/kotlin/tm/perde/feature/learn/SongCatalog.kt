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
import tm.perde.core.midi.MidiFile
import tm.perde.core.midi.Song
import tm.perde.core.midi.SongText
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.components.Motif

/** Shelves of the songbook. */
enum class SongKind { Favorites, Classical, Ragtime }

/** A built-in piece. Level 1 is a first tune, 5 a real challenge. */
class CatalogSong(
    val id: String,
    private val title: String,
    private val titleTr: String,
    private val composer: String,
    private val names: SongNames,
    val level: Int,
    val kind: SongKind,
    val seconds: Int,
    private val notes: () -> Song,
) {
    val motif: Motif? get() = MOTIFS[id]

    fun title(locale: Locale = Locale.getDefault()) = when (locale.language) {
        "tr" -> titleTr
        "ru" -> names.russian[id] ?: title
        "tk" -> names.turkmen[id] ?: title
        else -> title
    }

    fun composer(locale: Locale = Locale.getDefault()): String {
        val folk = composer.startsWith("Traditional")
        return when (locale.language) {
            "tr" -> if (folk) "Halk ezgisi" else composer
            "ru" -> if (folk) "Народная мелодия" else names.russian["@$composer"] ?: composer
            "tk" -> if (folk) "Halk sazy" else composer
            else -> composer
        }
    }

    /** Everything a search may ask for: the piece is found by its name in any of the languages. */
    val searchable: String
        get() = listOfNotNull(
            title, titleTr, names.russian[id], names.turkmen[id], composer, names.russian["@$composer"],
        ).joinToString("\n")

    /** Reads the notes. Takes a moment for the long pieces, so not on the main thread. */
    fun load(): Song = notes()

    private companion object {
        /** Where a title suggests a picture; every other song gets one by its name. */
        val MOTIFS = buildMap {
            put(Motif.Moon, "moonlight clair_de_lune moonlight_1_full moonlight_3 nocturne_9_2 nocturne_9_1 lullaby traumerei gondola_song consolation_3 berceuse_dolly")
            put(Motif.Stars, "twinkle silent_night first_noel nocturne_27_2 great_gate")
            put(Motif.Waves, "blue_danube arabesque_1 aeolian_harp nocturne_72_1 fantaisie_impromptu amazing_grace katibim impromptu_3")
            put(Motif.Snow, "jingle_bells merry_christmas carol_bells vivaldi_winter kalinka korobeiniki")
            put(Motif.Fire, "revolutionary symphony_5 toccata_fugue rach_c_sharp lost_penny hava_nagila rach_g_minor")
            put(Motif.Night, "rising_sun entertainer entertainer_full solace elite_syncopations bella_ciao")
            put(Motif.Hills, "mountain_king mountain_king_full march_of_trolls foreign_lands scarborough_fair wild_horseman")
            put(Motif.Leaves, "greensleeves vivaldi_spring maple_leaf_rag pineapple_rag happy_farmer auld_lang_syne gnossienne_1 swan_lake")
            put(Motif.Drops, "raindrop prelude_in_c gymnopedie gymnopedie_1_full gymnopedie_3 goldberg_aria prelude_28_4 air_g_string")
            put(Motif.Dance, "minute_waltz waltz_69_2 brahms_waltz can_can anitras_dance bethena la_traviata minuet minuet_g_minor cucaracha")
            put(Motif.March, "stars_and_stripes liberty_bell wedding_march wooden_soldiers turkish_march rondo_alla_turca william_tell saints carmen_prelude")
            put(Motif.Sun, "ode_to_joy happy_birthday spanish_romance wedding_troldhaugen promenade fur_elise fur_elise_full canon")
        }.flatMap { (motif, ids) -> ids.split(' ').map { it to motif } }.toMap()
    }
}

/** Titles, and composers after an "@", in the languages that the songs themselves do not know. */
class SongNames(val russian: Map<String, String> = emptyMap(), val turkmen: Map<String, String> = emptyMap()) {
    companion object {
        /** One name per line: id, tab, name. */
        fun parse(text: String): Map<String, String> =
            text.lines().filter { '\t' in it }.associate { it.substringBefore('\t') to it.substringAfter('\t').trim() }
    }
}

/** The public-domain pieces that ship with the app, arranged or performed for it. */
@Singleton
class SongCatalog @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val library: MusicLibrary,
) {
    private val mutex = Mutex()
    private var cached: List<CatalogSong>? = null

    suspend fun songs(): List<CatalogSong> = mutex.withLock {
        cached ?: withContext(Dispatchers.Default) {
            val assets = context.assets
            fun names(language: String) =
                SongNames.parse(assets.open("names/$language.tsv").bufferedReader().use { it.readText() })
            val names = SongNames(names("ru"), names("tk"))
            val tunes = assets.list("songs").orEmpty().sorted().map { file ->
                parse(file, assets.open("songs/$file").bufferedReader().use { it.readText() }, names)
            }
            val classics = parseIndex(assets.open("classics/index.tsv").bufferedReader().use { it.readText() }, names) { id ->
                assets.open("classics/$id.mid").use { it.readBytes() }
            }
            (tunes + classics).sortedBy { it.level }
        }.also { cached = it }
    }

    /** Opens a built-in piece, a recording or an import by its song id. */
    suspend fun open(id: String): OpenedSong? = withContext(Dispatchers.Default) {
        MusicLibrary.libraryId(id)?.let { number ->
            return@withContext library.load(number)?.let { (item, song) -> OpenedSong(item.title, "", null, null, song) }
        }
        songs().firstOrNull { it.id == id }
            ?.let { OpenedSong(it.title(), it.composer(), it.motif, it.level, it.load()) }
    }

    companion object {
        fun parse(file: String, text: String, names: SongNames = SongNames()): CatalogSong {
            val entry = SongText.parse(text)
            val composer = entry.fields.getValue("composer")
            return CatalogSong(
                id = file.removeSuffix(".txt").substringAfter('_'),
                title = entry.fields.getValue("title"),
                titleTr = entry.fields.getValue("titleTr"),
                composer = composer,
                names = names,
                level = entry.fields.getValue("level").toInt(),
                kind = if (composer == "Scott Joplin") SongKind.Ragtime else SongKind.Favorites,
                seconds = (entry.song.duration / 1_000_000).toInt(),
                notes = { entry.song },
            )
        }

        /** One piece per line: id, level, title, Turkish title, composer, seconds. */
        fun parseIndex(text: String, names: SongNames = SongNames(), file: (id: String) -> ByteArray): List<CatalogSong> =
            text.lines().filter { it.isNotBlank() }.map { line ->
                val (id, level, title, titleTr, composer) = line.split('\t')
                CatalogSong(
                    id, title, titleTr, composer, names, level.toInt(),
                    kind = if (composer == "Scott Joplin" || composer == "John Philip Sousa") SongKind.Ragtime else SongKind.Classical,
                    seconds = line.substringAfterLast('\t').toInt(),
                    notes = { MidiFile.read(file(id), title) },
                )
            }
    }
}

class OpenedSong(val title: String, val composer: String, val motif: Motif?, val level: Int?, val song: Song)
