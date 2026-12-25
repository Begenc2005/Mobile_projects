package tm.perde.feature.learn

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import tm.perde.core.midi.NoteNaming
import tm.perde.core.midi.PianoRange
import tm.perde.core.ui.components.LocalStillAt
import tm.perde.core.ui.components.Motif
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.stage.StageState
import tm.perde.core.ui.theme.PerdeTheme
import tm.perde.core.ui.theme.ThemeId
import tm.perde.core.ui.theme.colorsOf
import tm.perde.feature.learn.game.Feedback
import tm.perde.feature.learn.game.GameActions
import tm.perde.feature.learn.game.GameContent
import tm.perde.feature.learn.game.GameMode
import tm.perde.feature.learn.game.GameResult
import tm.perde.feature.learn.game.GameSession
import tm.perde.feature.learn.game.GameSetup
import tm.perde.feature.learn.game.GameUiState
import tm.perde.feature.learn.game.HandChoice
import tm.perde.feature.learn.game.Judgement
import tm.perde.feature.learn.game.Phase
import tm.perde.feature.learn.game.SongPlayer

private const val PHONE = "w891dp-h411dp-xhdpi"

@RunWith(AndroidJUnit4::class)
class GameScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val audio = FakeAudio()
    private val stage = StageState().apply {
        ribbonsRise = false
        worker = Executor(Runnable::run)
    }
    private val songs = File("src/main/assets/songs").listFiles()!!.sorted()
        .map { SongCatalog.parse(it.name, it.readText()) }
    private val folder = File("src/main/assets/classics")
    private val classics = SongCatalog.parseIndex(File(folder, "index.tsv").readText()) { File(folder, "$it.mid").readBytes() }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val directory = File(System.getProperty("perde.screenshots")!!).apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    /** Plays a song perfectly up to a point and leaves the screen in the middle of it. */
    private fun midSong(id: String, mode: GameMode, hands: HandChoice, theme: ThemeId, seconds: Double, ui: GameUiState) {
        val song = (songs + classics).first { it.id == id }.load()
        val player = SongPlayer(audio, stage, GameSession(song, mode, hands))
        var now = 1_000_000_000_000L
        player.play()
        player.frame(now)
        val held = ArrayDeque<Pair<Long, Int>>()
        repeat((seconds * 60).toInt()) {
            now += 16_666_667
            player.frame(now)
            for (n in song.notes) {
                if (player.session.isPractised(n.hand) && n.start <= player.songTime &&
                    player.session.press(n.note, player.songTime).takeIf { n.start > player.songTime - 17_000 } != null
                ) {
                    stage.noteOn(n.note, 0.8f, SongPlayer.colorOf(n.hand))
                    stage.celebrate(n.note)
                    held += n.end to n.note
                }
            }
            held.removeAll { (end, note) -> (end < player.songTime).also { if (it) stage.noteOff(note) } }
            stage.step(1 / 60f, 0.12f)
        }
        if (mode == GameMode.Learn) {
            player.session.wanted { note, hand -> stage.hint[note - PianoRange.FIRST] = SongPlayer.colorOf(hand) }
        }
        val shown = song.notes.filter { mode == GameMode.Watch || it.hand in player.session.hands }.map { it.note }
        compose.setContent {
            PerdeTheme(colorsOf(theme)) {
                GameContent(
                    ui, stage, player, { shown.min()..shown.max() }, audio,
                    PlayerPreferences(naming = NoteNaming.Solfege), GameActions(),
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun playingBothHands() {
        midSong(
            "minuet", GameMode.Play, HandChoice.Both, ThemeId.ConcertHall, 6.3,
            GameUiState(
                Phase.Running, title = "Sol Majör Menuet", setup = GameSetup(GameMode.Play, HandChoice.Both),
                score = 12_480, combo = 24, multiplier = 3,
            ),
        )
        screenshot("game-play")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun listening() {
        midSong(
            "fur_elise", GameMode.Watch, HandChoice.Both, ThemeId.Cosmic, 9.1,
            GameUiState(Phase.Running, title = "Für Elise", setup = GameSetup(GameMode.Watch)),
        )
        screenshot("game-watch")
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun learningTheRightHand() {
        midSong(
            "ode_to_joy", GameMode.Learn, HandChoice.Right, ThemeId.NeonNight, 7.4,
            GameUiState(Phase.Running, title = "Neşeye Övgü", setup = GameSetup(), score = 1_700, combo = 9),
        )
        screenshot("game-learn")
    }

    private fun show(ui: GameUiState, actions: GameActions = GameActions(), theme: ThemeId = ThemeId.ConcertHall) =
        compose.setContent {
            PerdeTheme(colorsOf(theme)) {
                CompositionLocalProvider(LocalStillAt provides 1.3f) { GameContent(ui, stage, null, { null }, audio, PlayerPreferences(), actions) }
            }
        }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun setupReportsChoices() {
        val log = mutableListOf<Any>()
        show(
            GameUiState(Phase.Setup, "clair_de_lune", "Ay Işığı (Clair de Lune)", "Claude Debussy", Motif.Moon, canBeEasier = true),
            GameActions(change = { log += it }, start = { log += "start" }),
        )
        screenshot("game-setup")
        compose.onNodeWithText("Çal").performClick()
        compose.onNodeWithText("İki el").performClick()
        compose.onNodeWithText("Başla").performClick()
        assertEquals(
            listOf(GameSetup(mode = GameMode.Play), GameSetup(hands = HandChoice.Both), "start"),
            log,
        )
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun resultShowsStarsAndFigures() {
        show(
            GameUiState(
                Phase.Finished, title = "Neşeye Övgü", setup = GameSetup(GameMode.Play),
                result = GameResult(18_640, 96, 3, 58, 55, 5, 1, 1, 2), newBest = true,
            ),
        )
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNodeWithText("Yeni rekorun").assertExists()
        compose.onNodeWithText("%96").assertExists()
        screenshot("game-result")
    }

    @Test
    @Config(qualifiers = "tr-rTR-w640dp-h360dp-xhdpi")
    fun pausedOnASmallPhone() {
        var resumed = false
        show(
            GameUiState(Phase.Paused, title = "Ay Işığı Sonatı (giriş)", feedback = Feedback(Judgement.Good, 1)),
            GameActions(resume = { resumed = true }),
        )
        screenshot("game-paused-small")
        compose.onNodeWithText("Devam et").performClick()
        assertEquals(true, resumed)
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun aLongRunSetsTheStageOnFire() {
        stage.heat = 0.9f
        midSong(
            "nocturne_9_2", GameMode.Play, HandChoice.Both, ThemeId.Sakura, 12.0,
            GameUiState(
                Phase.Running, title = "Noktürn Mi bemol, Op. 9 No. 2", setup = GameSetup(GameMode.Play, HandChoice.Both),
                score = 41_220, combo = 58, multiplier = 4,
            ),
        )
        screenshot("game-heat")
    }

    @Test
    @Config(qualifiers = "ru-rRU-$PHONE")
    fun favouritesAndRecentSongs() {
        val names = SongNames(
            SongNames.parse(File("src/main/assets/names/ru.tsv").readText()),
            SongNames.parse(File("src/main/assets/names/tk.tsv").readText()),
        )
        val all = File("src/main/assets/songs").listFiles()!!.sorted().map { SongCatalog.parse(it.name, it.readText(), names) }
        val hearts = mutableListOf<Pair<String, Boolean>>()
        val opened = mutableListOf<String>()
        compose.setContent {
            PerdeTheme(colorsOf(ThemeId.Cosmic)) {
                CompositionLocalProvider(LocalStillAt provides 2f) {
                    SongsContent(
                        all.mapIndexed { i, s ->
                            SongRow(
                                s.id, s.title(), s.composer(), s.level, 0, s.kind, s.seconds, s.motif,
                                favorite = i % 5 == 0, openedAt = if (i in 3..5) 100L - i else 0, searchable = s.searchable,
                            )
                        },
                        {}, { opened += it }, {}, onFavorite = { id, on -> hearts += id to on },
                    )
                }
            }
        }
        screenshot("songs-ru")
        compose.onNodeWithText("Избранное").performClick()
        screenshot("songs-ru-loved")
        compose.onNodeWithContentDescription("В избранное: Мерцай, мерцай, звёздочка").performClick()
        assertEquals(listOf("twinkle" to false), hearts)
        compose.onNodeWithText("Недавние").performClick()
        compose.onNodeWithContentDescription("Случайная песня").performClick()
        assertEquals(true, opened.single() in listOf("ode_to_joy", "happy_birthday", "jingle_bells"))
        compose.onNodeWithText("Все").performClick()
        // Found by its Turkish name although the app speaks Russian.
        compose.onNodeWithText("Поиск песен").performClick()
        compose.onNodeWithContentDescription("Поиск песен").performTextInput("kugu")
        compose.onNodeWithText("Лебединое озеро (тема)").assertExists()
    }

    private fun songs(moving: Boolean = false, open: (String) -> Unit = {}) = compose.setContent {
        PerdeTheme(colorsOf(ThemeId.ConcertHall)) {
            CompositionLocalProvider(LocalStillAt provides 2f) {
                SongsContent(
                    (songs + classics).sortedBy { it.level }.mapIndexed { i, s ->
                        SongRow(
                            s.id, s.title(java.util.Locale.forLanguageTag("tr")), s.composer(), s.level,
                            (7 - i).coerceIn(0, 3), s.kind, s.seconds, s.motif,
                        )
                    },
                    {}, open, {}, moving = moving,
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun songList() {
        var opened = ""
        songs { opened = it }
        screenshot("songs")
        compose.onNodeWithText("Neşeye Övgü").performClick()
        assertEquals("ode_to_joy", opened)
        compose.onNodeWithContentDescription("Geri").assertExists()
        compose.onNodeWithText("Klasik").performClick()
        screenshot("songs-classical")
        compose.onNodeWithText("MIDI dosyası aç").assertExists()
    }

    @Test
    @Config(qualifiers = "tr-rTR-$PHONE")
    fun searchForgivesMissingAccents() {
        songs()
        compose.onNodeWithContentDescription("Şarkı ara").assertDoesNotExist() // no field that could grab the focus
        compose.onNodeWithText("Şarkı ara").performClick()
        compose.onNodeWithContentDescription("Şarkı ara").performTextInput("uskudar")
        compose.onNodeWithText("Üsküdar'a Gider İken (Kâtibim)").assertExists()
        compose.onNodeWithContentDescription("Şarkı ara").performTextClearance()
        compose.onNodeWithContentDescription("Şarkı ara").performTextInput("yok böyle bir şey")
        compose.onNodeWithText("Bu adla bir şarkı yok", substring = true).assertExists()
        screenshot("songs-nothing")
    }

    @Test
    @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
    fun songListOnATablet() {
        songs()
        screenshot("songs-tablet")
    }
}
