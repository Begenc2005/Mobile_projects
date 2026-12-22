package tm.perde.feature.learn

import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tm.perde.core.midi.ChordDetector
import tm.perde.core.midi.Hand
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.easy

class SongCatalogTest {
    private val songs = File("src/main/assets/songs").listFiles()!!.sorted()
        .map { SongCatalog.parse(it.name, it.readText()) }

    private val folder = File("src/main/assets/classics")
    private val classics = SongCatalog.parseIndex(File(folder, "index.tsv").readText()) { File(folder, "$it.mid").readBytes() }

    private fun song(id: String) = songs.first { it.id == id }.load()

    private fun melody(id: String) = song(id).notes.filter { it.hand == Hand.Right }
        .groupBy { it.start }.toSortedMap().values.map { chord -> chord.maxOf { it.note } }

    /** Pitches relative to the first note, which is how a tune is recognized. */
    private fun shape(id: String, count: Int) = melody(id).take(count).let { m -> m.map { it - m[0] } }

    @Test
    fun `every piece parses, has two hands and a sensible length`() {
        assertEquals(34, songs.size)
        assertEquals(songs.size, songs.map { it.id }.toSet().size)
        for (s in songs) {
            val song = s.load()
            assertTrue(s.id, s.level in 1..5)
            assertTrue(s.id, song.hasHand(Hand.Left) && song.hasHand(Hand.Right))
            assertTrue("${s.id} lasts ${song.duration}", song.duration in 14_000_000L..200_000_000L)
            assertTrue(s.id, song.barLines.size >= 8)
        }
    }

    @Test
    fun `no key is struck twice at once or needs an impossible hand`() {
        for (s in songs) {
            for ((time, chord) in s.load().notes.groupBy { it.start }) {
                assertEquals("${s.id} at $time", chord.size, chord.map { it.note }.toSet().size)
                for (hand in chord.groupBy { it.hand }.values) {
                    assertTrue("${s.id} at $time", hand.size <= 5)
                }
            }
        }
    }

    @Test
    fun `the tunes begin the way everybody knows them`() {
        assertEquals(listOf(0, 0, 7, 7, 9, 9, 7), shape("twinkle", 7))
        assertEquals(listOf(0, 0, 1, 3, 3, 1, 0, -2, -4, -4, -2, 0), shape("ode_to_joy", 12))
        assertEquals(listOf(0, 0, 2, 0, 5, 4), shape("happy_birthday", 6))
        assertEquals(listOf(0, 2, 0, -3), shape("silent_night", 4))
        assertEquals(listOf(0, -1, 0, -1, 0, -5, -2, -4, -7), shape("fur_elise", 9))
        assertEquals(listOf(0, -7, -5, -3, -2, 0, -7, -7), shape("minuet", 8))
        assertEquals(listOf(0, -2, -3, -2, 1), shape("turkish_march", 5))
        assertEquals(listOf(0, 1, 2, 10, 2, 10, 2, 10), shape("entertainer", 8))
    }

    @Test
    fun `the new tunes begin the way everybody knows them`() {
        assertEquals(listOf(0, 1, 0, -2, -4, -5, -4, -2), shape("katibim", 8))
        assertEquals(listOf(0, -5, -4, -2, -4, -5, -7), shape("korobeiniki", 7))
        assertEquals(listOf(0, 5, 7, 8, 5), shape("bella_ciao", 5))
        assertEquals(listOf(0, 0, 4, 1, 0, 4, 4), shape("hava_nagila", 7))
        assertEquals(listOf(0, 0, 7, 7, 7, 2, 3, 2, 0), shape("scarborough_fair", 9))
        assertEquals(listOf(0, 4, 5, 7), shape("saints", 4))
        assertEquals(listOf(0, -1, 0, -3), shape("carol_bells", 4))
        assertEquals(listOf(0, 0, 0, 5, 9), shape("cucaracha", 5))
    }

    @Test
    fun `the full scores all open and are what the index says`() {
        assertEquals(87, classics.size)
        val files = folder.list()!!.filter { it.endsWith(".mid") }.map { it.removeSuffix(".mid") }.toSet()
        assertEquals(files, classics.map { it.id }.toSet())
        assertEquals(121, (songs + classics).map { it.id }.toSet().size)
        for (c in classics) {
            val song = c.load()
            assertTrue(c.id, c.level in 1..5 && c.title(java.util.Locale.ENGLISH).isNotBlank())
            assertTrue(c.id, song.hasHand(Hand.Left) && song.hasHand(Hand.Right))
            assertTrue(c.id, song.barLines.size >= 8)
            assertEquals(c.id, c.seconds.toDouble(), song.duration / 1e6, 8.0)
            // A performance, not a music box: loud and soft, and never two hammers on one string.
            val loudness = song.notes.map { it.velocity }
            assertTrue(c.id, loudness.max() - loudness.min() > 0.15f)
            for ((time, chord) in song.notes.groupBy { it.start }) {
                assertEquals("${c.id} at $time", chord.size, chord.map { it.note }.toSet().size)
            }
        }
    }

    @Test
    fun `every piece has an easy version a beginner can hold`() {
        for (s in songs + classics) {
            val easy = s.load().easy()
            assertTrue(s.id, easy.hasHand(Hand.Right) && easy.notes.size >= 20)
            for (hand in Hand.entries) {
                for ((a, b) in easy.notes.filter { it.hand == hand }.zipWithNext()) {
                    assertTrue("${s.id} $hand $a $b", b.start - a.start >= 200_000)
                }
            }
        }
    }

    @Test
    fun `the harmony of the prelude is intact`() {
        val prelude = song("prelude_in_c")
        val names = prelude.barLines.take(4).mapIndexed { i, from ->
            val to = prelude.barLines[i + 1]
            ChordDetector.detect(prelude.notes.filter { it.start in from until to }.map { it.note })
                ?.name(NoteNaming.Letters)
        }
        assertEquals(listOf("C", "Dm7/C", "G7/B", "C"), names)
    }

    @Test
    fun `every piece has a name in every language`() {
        fun names(language: String) = SongNames.parse(File("src/main/assets/names/$language.tsv").readText())
        val names = SongNames(names("ru"), names("tk"))
        val all = File("src/main/assets/songs").listFiles()!!.map { SongCatalog.parse(it.name, it.readText(), names) } +
            SongCatalog.parseIndex(File(folder, "index.tsv").readText(), names) { error("not needed") }
        assertEquals(121, all.size)
        val ids = all.map { it.id }.toSet()
        assertEquals(ids, names.russian.keys.filterNot { it.startsWith("@") }.toSet())
        assertEquals(ids, names.turkmen.keys)
        val cyrillic = Regex("[а-яА-ЯёЁ]")
        for (song in all) {
            assertTrue(song.id, cyrillic.containsMatchIn(song.title(Locale.forLanguageTag("ru"))))
            assertTrue(song.id, cyrillic.containsMatchIn(song.composer(Locale.forLanguageTag("ru"))))
            assertTrue(song.id, !cyrillic.containsMatchIn(song.title(Locale.forLanguageTag("tk"))))
        }
        val swan = all.first { it.id == "swan_lake" }
        assertEquals("Лебединое озеро (тема)", swan.title(Locale.forLanguageTag("ru-RU")))
        assertTrue("Kuğu" in swan.searchable && "Чайковский" in swan.searchable && "Swan" in swan.searchable)
    }
}
