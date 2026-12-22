package tm.perde.feature.learn.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.perde.core.ui.components.Motif
import kotlinx.serialization.Serializable
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PlayerListener
import tm.perde.core.midi.Hand
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Song
import tm.perde.core.midi.easy
import tm.perde.core.midi.isDemanding
import tm.perde.core.midi.library.BestScore
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.stage.NoteColor
import tm.perde.core.ui.stage.StageState
import tm.perde.feature.learn.SongCatalog

/** [watch] opens the song ready to listen to, as for a recording of one's own. */
@Serializable
data class GameRoute(val songId: String, val watch: Boolean = false)

enum class Phase { Loading, Setup, Running, Paused, Finished, Missing }

data class GameSetup(
    val mode: GameMode = GameMode.Learn,
    val hands: HandChoice = HandChoice.Right,
    val speed: Float = 1f,
    /** One finger per hand instead of every note of the score. */
    val easy: Boolean = false,
)

/** [serial] tells two equal judgements in a row apart. */
data class Feedback(val judgement: Judgement, val serial: Int)

data class GameUiState(
    val phase: Phase = Phase.Loading,
    val songId: String = "",
    val title: String = "",
    val composer: String = "",
    val motif: Motif? = null,
    val setup: GameSetup = GameSetup(),
    val twoHands: Boolean = true,
    /** Whether there is an easy version worth offering. */
    val canBeEasier: Boolean = false,
    val score: Int = 0,
    val combo: Int = 0,
    val multiplier: Int = 1,
    val feedback: Feedback? = null,
    val result: GameResult? = null,
    val newBest: Boolean = false,
    /** First end of a loop that is being set, in song time. */
    val loopStart: Long? = null,
    val looping: Boolean = false,
)

@HiltViewModel
class GameViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val audio: PianoAudio,
    private val catalog: SongCatalog,
    private val library: MusicLibrary,
    repository: PreferencesRepository,
) : ViewModel() {
    private val route = handle.toRoute<GameRoute>()

    val preferences: StateFlow<PlayerPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerPreferences())

    val stage = StageState().apply { ribbonsRise = false }
    val notes: NoteSink = audio

    var ui by mutableStateOf(GameUiState())
        private set

    /** Null until the song has been loaded. Replaced whenever a new run starts. */
    var player by mutableStateOf<SongPlayer?>(null)
        private set

    private var original: Song? = null
    private var simple: Song? = null
    private var song: Song? = null
    private val pressed = HashSet<Int>()

    private val listener = object : PlayerListener {
        override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) = onPress(note, velocity, timeNanos)
        override fun onNoteOff(note: Int, timeNanos: Long) {
            if (pressed.remove(note)) stage.noteOff(note)
        }
    }

    init {
        audio.addListener(listener)
        // The keys must match the notes on screen here, whatever free play is set to.
        audio.setTranspose(0)
        viewModelScope.launch {
            val opened = runCatching { catalog.open(route.songId) }.getOrNull()
            if (opened == null || opened.song.notes.isEmpty()) {
                ui = ui.copy(phase = Phase.Missing)
                return@launch
            }
            library.markOpened(route.songId, System.currentTimeMillis())
            val loaded = opened.song
            original = loaded
            val demanding = withContext(Dispatchers.Default) {
                simple = loaded.easy()
                loaded.isDemanding()
            }
            val both = loaded.hasHand(Hand.Left) && loaded.hasHand(Hand.Right)
            val setup = GameSetup(
                mode = if (route.watch) GameMode.Watch else GameMode.Learn,
                hands = if (both && !route.watch) HandChoice.Right else HandChoice.Both,
                easy = demanding && !route.watch && (opened.level ?: 3) >= 3,
            )
            ui = GameUiState(
                Phase.Setup, route.songId, opened.title, opened.composer, opened.motif, setup, both, demanding,
            )
            prepare()
        }
    }

    /** Lowest and highest key the screen has to show: the player's own hands come first. */
    fun range(): IntRange? {
        val song = song ?: return null
        val session = player?.session
        val shown = song.notes.filter { session == null || ui.setup.mode == GameMode.Watch || it.hand in session.hands }
        return if (shown.isEmpty()) null else shown.minOf { it.note }..shown.maxOf { it.note }
    }

    fun change(setup: GameSetup) {
        ui = ui.copy(setup = setup)
        prepare()
    }

    private fun prepare() {
        // Listening is for the real thing.
        song = if (ui.setup.easy && ui.setup.mode != GameMode.Watch) simple else original
        val song = song ?: return
        player?.pause()
        stage.heat = 0f
        stage.releaseAll()
        pressed.clear()
        val setup = ui.setup
        player = SongPlayer(audio, stage, GameSession(song, setup.mode, setup.hands, setup.speed))
        showHints()
        stage.wake()
    }

    fun start() {
        if (ui.phase == Phase.Finished || player?.finished == true) prepare()
        ui = ui.copy(phase = Phase.Running, score = 0, combo = 0, multiplier = 1, feedback = null,
            result = null, loopStart = null, looping = false)
        player?.play()
        stage.wake()
    }

    fun restart() {
        prepare()
        start()
    }

    fun pause() {
        if (ui.phase != Phase.Running) return
        player?.pause()
        ui = ui.copy(phase = Phase.Paused)
    }

    fun resume() {
        if (ui.phase != Phase.Paused) return
        player?.play()
        ui = ui.copy(phase = Phase.Running)
        stage.wake()
    }

    fun backToSetup() {
        ui = ui.copy(phase = Phase.Setup, result = null, loopStart = null, looping = false)
        prepare()
    }

    /** [fraction] of the whole song. */
    fun seek(fraction: Float) {
        val song = song ?: return
        player?.seek((song.duration * fraction.coerceIn(0f, 1f)).toLong())
        stage.wake()
    }

    /** First press marks the start of the section, the second its end, the third lets go of it. */
    fun toggleLoop() {
        val player = player ?: return
        val start = ui.loopStart
        when {
            ui.looping -> {
                player.loop = null
                ui = ui.copy(looping = false, loopStart = null)
            }
            start == null -> ui = ui.copy(loopStart = maxOf(0L, player.songTime))
            player.songTime > start + 1_000_000 -> {
                player.loop = start..player.songTime
                ui = ui.copy(looping = true)
            }
            else -> ui = ui.copy(loopStart = null)
        }
    }

    private fun onPress(note: Int, velocity: Float, timeNanos: Long) {
        val player = player
        val session = player?.session
        val judging = ui.phase == Phase.Running && session != null
        val judgement = if (judging) session.press(note, player.timeAt(timeNanos)) else null
        val color = when {
            judgement == null -> NoteColor.PITCH
            handOf(note) == Hand.Left -> NoteColor.LEFT
            else -> NoteColor.RIGHT
        }
        if (pressed.add(note)) stage.noteOn(note, velocity, color)
        if (judgement != null) {
            if (judgement == Judgement.Perfect) stage.celebrate(note)
            show(judgement, session!!)
        } else if (judging) {
            warm(session)
            ui = ui.copy(combo = session.combo, multiplier = session.multiplier)
        }
        showHints()
    }

    /** The hand of the note that a press at this moment belongs to. */
    private fun handOf(note: Int): Hand {
        val time = player?.songTime ?: 0
        val nearest = song?.notes.orEmpty().filter { it.note == note }.minByOrNull { abs(it.start - time) }
        return nearest?.hand ?: Hand.Right
    }

    /** The stage warms up with every note of an unbroken run. */
    private fun warm(session: GameSession) {
        stage.heat = ((session.combo - 6) / 40f).coerceIn(0f, 1f)
    }

    private fun show(judgement: Judgement, session: GameSession) {
        warm(session)
        ui = ui.copy(
            score = session.score,
            combo = session.combo,
            multiplier = session.multiplier,
            feedback = Feedback(judgement, (ui.feedback?.serial ?: 0) + 1),
        )
    }

    /** Lights up the keys the song is waiting for. */
    private fun showHints() {
        stage.hint.fill(0)
        val player = player ?: return
        val session = player.session
        val gate = session.gate() ?: return
        // Only once the notes are close, or the hint would run ahead of what falls.
        if (gate - player.songTime > 900_000 * session.speed) return
        session.wanted { note, hand -> stage.hint[note - PianoRange.FIRST] = SongPlayer.colorOf(hand) }
    }

    fun loudness(): Float = audio.loudness()

    /** Called for every frame. Returns whether the song is running. */
    fun frame(nanos: Long): Boolean {
        val player = player ?: return false
        val running = player.frame(nanos) { show(Judgement.Miss, player.session) }
        if (running && player.session.mode == GameMode.Learn) showHints()
        if (running && player.finished) finish(player.session)
        return running
    }

    private fun finish(session: GameSession) {
        stage.hint.fill(0)
        stage.heat = 0f
        if (session.mode == GameMode.Watch) {
            backToSetup()
            return
        }
        val result = session.result()
        ui = ui.copy(phase = Phase.Finished, result = result, newBest = false)
        // A slowed-down run is practice; only the real tempo or faster counts.
        if (session.speed < 0.99f) return
        val id = if (ui.setup.easy) route.songId + EASY else route.songId
        viewModelScope.launch {
            val best = library.record(BestScore(id, result.score, result.stars, result.accuracy))
            ui = ui.copy(newBest = best && result.stars > 0)
        }
    }

    override fun onCleared() {
        player?.pause()
        audio.stopSong()
        audio.removeListener(listener)
        audio.setTranspose(preferences.value.transpose)
    }

    companion object {
        /** Marks the scores of easy versions. */
        const val EASY = "~easy"
    }
}
