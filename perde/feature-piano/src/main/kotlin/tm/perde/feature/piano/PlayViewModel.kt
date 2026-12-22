package tm.perde.feature.piano

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.perde.core.audio.AudioState
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PlayerListener
import tm.perde.core.audio.SoundSettings
import tm.perde.core.audio.TakeRecorder
import tm.perde.core.midi.Chord
import tm.perde.core.midi.ChordDetector
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.stage.StageState

/** Short messages that show for a moment. */
sealed interface PlayMessage {
    data class Saved(val title: String) : PlayMessage
    data object NothingRecorded : PlayMessage
    data object SoundFontLoaded : PlayMessage
    data object SoundFontFailed : PlayMessage
}

data class PlayUiState(
    val preferences: PlayerPreferences = PlayerPreferences(),
    val pedals: Set<Pedal> = emptySet(),
    val audio: AudioState = AudioState.Starting,
    /** 0..1; at 1 every recording of the instrument is in memory. */
    val loading: Float = 1f,
    val midiDevices: List<String> = emptyList(),
    val recording: Boolean = false,
    val metronome: Boolean = false,
    val chord: Chord? = null,
    val message: PlayMessage? = null,
)

@HiltViewModel
class PlayViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val audio: PianoAudio,
    private val repository: PreferencesRepository,
    private val library: MusicLibrary,
) : ViewModel() {

    private data class Local(
        val pedals: Set<Pedal> = emptySet(),
        val recording: Boolean = false,
        val metronome: Boolean = false,
        val chord: Chord? = null,
        val message: PlayMessage? = null,
    )

    private val local = MutableStateFlow(Local())
    private var recorder: TakeRecorder? = null

    val stage = StageState()

    /** The keyboard plays straight into the engine; notes never pass through UI state. */
    val notes: NoteSink = audio

    val state: StateFlow<PlayUiState> = combine(
        local, repository.preferences, audio.state, audio.loading, audio.midiDevices,
    ) { local, preferences, audioState, loading, midi ->
        val pedals = if (preferences.sustainOn) local.pedals + Pedal.Sustain else local.pedals
        PlayUiState(
            preferences, pedals, audioState, loading, midi,
            local.recording, local.metronome, local.chord, local.message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayUiState())

    // Keys that are down, as bits, for naming chords.
    private var low = 0L
    private var high = 0L

    private val listener = object : PlayerListener {
        override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) {
            if (!active) return
            stage.noteOn(note, velocity)
            recorder?.onNoteOn(note, velocity, timeNanos)
            if (note < 64) low = low or (1L shl note) else high = high or (1L shl (note - 64))
            nameChord()
        }

        override fun onNoteOff(note: Int, timeNanos: Long) {
            stage.noteOff(note)
            recorder?.onNoteOff(note, timeNanos)
            if (note < 64) low = low and (1L shl note).inv() else high = high and (1L shl (note - 64)).inv()
            nameChord()
        }
    }

    private var sustaining = false

    /** Whether free play is on screen; a song in the game must not light up this stage. */
    private var active = false

    init {
        audio.addListener(listener)
        // This screen is the first one and stays alive under the others, so it also keeps the
        // engine in line with the settings.
        val preferences = repository.preferences
        follow(preferences.map { it.instrument }, audio::setInstrument)
        follow(preferences.map { it.a4Hz }, audio::setTuning)
        follow(preferences.map { it.transpose }, audio::setTranspose)
        follow(preferences.map { it.sound }, audio::setSound)
        follow(preferences.map { it.sustainOn }) { down ->
            audio.setPedal(Pedal.Sustain, down)
            stage.pedalDown = down
            sustaining = down
            recorder?.onPedal(down, System.nanoTime())
        }
        follow(preferences.map { it.reduceMotion }) { stage.calm = it }
        follow(combine(preferences, local) { p, l -> if (l.metronome) p.bpm to p.beatsPerBar else 0 to 4 }) {
            audio.setMetronome(it.first, it.second)
        }
    }

    private fun <T> follow(flow: Flow<T>, apply: (T) -> Unit) {
        flow.distinctUntilChanged().onEach { apply(it) }.launchIn(viewModelScope)
    }

    fun loudness(): Float = audio.loudness()

    fun beat(): Int = audio.metronomeBeat()

    fun onShown() {
        active = true
    }

    fun onHidden() {
        active = false
        stage.releaseAll()
        low = 0
        high = 0
        nameChord()
        if (local.value.metronome) local.update { it.copy(metronome = false) }
        if (local.value.recording) toggleRecording()
        for (pedal in local.value.pedals) setPedal(pedal, false)
    }

    private fun nameChord() {
        val chord = ChordDetector.detect(low, high)
        if (chord != local.value.chord) local.update { it.copy(chord = chord) }
    }

    fun setPedal(pedal: Pedal, down: Boolean) {
        if (pedal == Pedal.Sustain) {
            // Remembered: the pedal is part of how somebody likes their piano to sound.
            change { it.copy(sustainOn = down) }
            return
        }
        audio.setPedal(pedal, down)
        local.update { it.copy(pedals = if (down) it.pedals + pedal else it.pedals - pedal) }
    }

    fun toggleMetronome() = local.update { it.copy(metronome = !it.metronome) }

    fun toggleRecording() {
        val running = recorder
        if (running == null) {
            recorder = TakeRecorder().also {
                if (sustaining) it.onPedal(true, System.nanoTime())
            }
            local.update { it.copy(recording = true, message = null) }
            return
        }
        recorder = null
        local.update { it.copy(recording = false) }
        if (running.isEmpty) {
            local.update { it.copy(message = PlayMessage.NothingRecorded) }
            return
        }
        val now = System.currentTimeMillis()
        val title = DateUtils.formatDateTime(
            context, now, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
        )
        val song = running.finish(title, System.nanoTime())
        viewModelScope.launch {
            library.add(ItemKind.Recording, song, now)
            local.update { it.copy(message = PlayMessage.Saved(title)) }
        }
    }

    fun messageShown() = local.update { it.copy(message = null) }

    fun change(change: (PlayerPreferences) -> PlayerPreferences) {
        viewModelScope.launch { repository.update(change) }
    }

    /** Heard while the slider is still moving; saved with [change] once it stops. */
    fun preview(sound: SoundSettings) = audio.setSound(sound)

    fun importSoundFont(uri: Uri) {
        viewModelScope.launch {
            val file = File(context.filesDir, "imported.sf2")
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        file.outputStream().use(input::copyTo)
                    }
                }.isSuccess
            }
            val ok = copied && audio.loadSoundFont(file) == null
            withContext(Dispatchers.IO) { file.delete() } // everything needed is in memory now
            local.update {
                it.copy(message = if (ok) PlayMessage.SoundFontLoaded else PlayMessage.SoundFontFailed)
            }
        }
    }

    override fun onCleared() {
        audio.removeListener(listener)
    }
}
