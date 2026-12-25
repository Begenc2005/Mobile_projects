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
import tm.perde.core.audio.Groove
import tm.perde.core.audio.Pedal
import tm.perde.core.audio.PianoAudio
import tm.perde.core.audio.PlayerListener
import tm.perde.core.audio.SoundSettings
import tm.perde.core.audio.TakeRecorder
import tm.perde.core.midi.Chord
import tm.perde.core.midi.ChordDetector
import tm.perde.core.midi.HelpedKeys
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.library.ItemKind
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.preferences.PlayerPreferences
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.stage.StageState

/** Short messages that show for a moment. */
sealed interface PlayMessage {
    data class Saved(val title: String) : PlayMessage
    data object NothingRecorded : PlayMessage
    data object LoopSaved : PlayMessage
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
    /** Null while the looper is put away. */
    val loop: LoopState? = null,
) {
    /** Beats in a bar of whatever keeps the time. */
    val beats: Int get() = if (preferences.groove == Groove.Click) preferences.beatsPerBar else preferences.groove.beats
}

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
        val loop: LoopState? = null,
    )

    private val local = MutableStateFlow(Local())
    private var recorder: TakeRecorder? = null

    val stage = StageState()

    private val helped = HelpedKeys(audio)

    /** The keyboard plays straight into the engine; notes never pass through UI state. */
    val notes: NoteSink = helped

    /** Set by the screen: a short tick under the finger. */
    var tick: () -> Unit = {}

    private val looper = Looper(
        audio,
        stage,
        onChange = { next -> local.update { if (it.loop == null) it else it.copy(loop = next) } },
        listener = { note, velocity, time ->
            if (velocity > 0f) recorder?.onNoteOn(note, velocity, time) else recorder?.onNoteOff(note, time)
        },
    )

    val state: StateFlow<PlayUiState> = combine(
        local, repository.preferences, audio.state, audio.loading, audio.midiDevices,
    ) { local, preferences, audioState, loading, midi ->
        val pedals = if (preferences.sustainOn) local.pedals + Pedal.Sustain else local.pedals
        PlayUiState(
            preferences, pedals, audioState, loading, midi,
            local.recording, local.metronome, local.chord, local.message, local.loop,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayUiState())

    // Keys that are down, as bits, for naming chords.
    private var low = 0L
    private var high = 0L

    private val listener = object : PlayerListener {
        override fun onNoteOn(note: Int, velocity: Float, timeNanos: Long) {
            if (!active) return
            stage.noteOn(note, velocity)
            // What was heard counts, also when the keys are transposed.
            val pitch = (note + transpose).coerceIn(PianoRange.FIRST, PianoRange.LAST)
            soundsAs[note] = pitch
            recorder?.onNoteOn(pitch, velocity, timeNanos)
            looper.onNoteOn(note, pitch, velocity, timeNanos, bar())
            if (note < 64) low = low or (1L shl note) else high = high or (1L shl (note - 64))
            nameChord()
        }

        override fun onNoteOff(note: Int, timeNanos: Long) {
            stage.noteOff(note)
            recorder?.onNoteOff(soundsAs[note], timeNanos)
            looper.onNoteOff(note, timeNanos)
            if (note < 64) low = low and (1L shl note).inv() else high = high and (1L shl (note - 64)).inv()
            nameChord()
        }

        override fun onSustain(down: Boolean, timeNanos: Long) = sustain(down, timeNanos)
    }

    /** Pedal of the screen or of a MIDI keyboard. */
    private fun sustain(down: Boolean, timeNanos: Long) {
        stage.pedalDown = down
        sustaining = down
        looper.pedal = down
        recorder?.onPedal(down, timeNanos)
    }

    private var sustaining = false
    private var transpose = 0
    private val soundsAs = IntArray(128) { it }
    private var latest = PlayerPreferences()

    /** Length of a bar while something keeps the beat, otherwise 0. */
    private fun bar(): Long =
        if (local.value.metronome) latest.groove.barNanos(latest.bpm, latest.beatsPerBar) else 0

    /** Whether free play is on screen; a song in the game must not light up this stage. */
    private var active = false

    init {
        audio.addListener(listener)
        // This screen is the first one and stays alive under the others, so it also keeps the
        // engine in line with the settings.
        val preferences = repository.preferences
        follow(preferences) { latest = it }
        follow(preferences.map { it.instrument }, audio::setInstrument)
        // The same instrument twice would only be louder.
        follow(preferences.map { p -> p.layer.takeIf { it != p.instrument } }, audio::setLayer)
        follow(preferences.map { it.a4Hz }, audio::setTuning)
        follow(preferences.map { it.transpose }) {
            transpose = it
            audio.setTranspose(it)
        }
        follow(preferences.map { Triple(it.tonality, it.scaleOnly, it.chord) }) { (tonality, only, chord) ->
            helped.tonality = tonality
            helped.muteOthers = only
            helped.chord = chord
            stage.guide = tonality
            stage.wake()
        }
        follow(preferences.map { it.vibrate }) { on -> helped.onStrike = { if (on) tick() } }
        follow(preferences.map { it.groove to it.drumLevel }) { audio.setGroove(it.first, it.second) }
        follow(preferences.map { it.sound }, audio::setSound)
        follow(preferences.map { it.sustainOn }) { down ->
            audio.setPedal(Pedal.Sustain, down)
            sustain(down, System.nanoTime())
        }
        follow(preferences.map { it.reduceMotion }) { stage.calm = it }
        follow(combine(preferences, local) { p, l -> if (l.metronome) p.bpm to p.beatsPerBar else 0 to 4 }) {
            audio.setMetronome(it.first, it.second)
        }
        follow(combine(preferences, local) { p, l -> if (l.metronome) p.groove.barNanos(p.bpm, p.beatsPerBar) else 0 }) {
            looper.retime(it)
        }
    }

    private fun <T> follow(flow: Flow<T>, apply: (T) -> Unit) {
        flow.distinctUntilChanged().onEach { apply(it) }.launchIn(viewModelScope)
    }

    /** Called for every frame. Returns whether something needs the next one. */
    fun frame(): Boolean {
        // The clock of touches and sound, which the loop was recorded with.
        val looping = looper.frame(System.nanoTime())
        return looping || local.value.metronome
    }

    fun openLooper(open: Boolean) {
        if (!open) looper.clear()
        local.update { it.copy(loop = if (open) looper.state else null) }
    }

    fun loopButton() {
        looper.press(System.nanoTime(), bar())
        stage.wake()
    }

    fun undoLoop() = looper.undo()

    fun loopProgress(): Float = looper.progress(System.nanoTime())

    fun saveLoop() {
        val now = System.currentTimeMillis()
        val song = looper.toSong(titleFor(now)) ?: return
        viewModelScope.launch {
            library.add(ItemKind.Recording, song, now)
            local.update { it.copy(message = PlayMessage.LoopSaved) }
        }
    }

    /** Plays the chosen scale up and down once. */
    fun hearScale() {
        val tonality = latest.tonality ?: return
        val from = 60 + tonality.root - if (tonality.root > 6) 12 else 0
        val up = (from..from + 12).filter { it in tonality }
        var due = System.nanoTime() + 60_000_000
        for (note in up + up.dropLast(1).reversed()) {
            val pitch = note + transpose
            audio.scheduleNoteOn(pitch, 0.55f, due)
            audio.scheduleNoteOff(pitch, due + 230_000_000)
            due += 240_000_000
        }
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
        openLooper(false)
        audio.stopSong()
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
        val title = titleFor(now)
        val song = running.finish(title, System.nanoTime())
        viewModelScope.launch {
            library.add(ItemKind.Recording, song, now)
            local.update { it.copy(message = PlayMessage.Saved(title)) }
        }
    }

    private fun titleFor(now: Long): String = DateUtils.formatDateTime(
        context, now, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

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
