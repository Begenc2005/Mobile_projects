package tm.perde.core.audio

import android.content.Context
import android.media.AudioManager
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tm.perde.core.midi.PianoRange
import tm.perde.core.midi.Song

@Singleton
internal class OboePianoAudio @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : PianoAudio {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Opening and closing a stream can block for tens of milliseconds, and must not overlap. */
    private val control = Dispatchers.IO.limitedParallelism(1)

    private val _state = MutableStateFlow(AudioState.Stopped)
    override val state: StateFlow<AudioState> = _state.asStateFlow()

    private val focus = AudioFocus(
        context = context,
        onGranted = { if (resumed) openStream() },
        onLost = {
            closeStream(AudioState.Interrupted)
        },
        onDuck = { duck -> post(NativePiano.MASTER_GAIN, value = if (duck) DUCKED_GAIN else 1f) },
        onBecomingNoisy = { allNotesOff() },
    )
    private var resumed = false
    private var streamJob: Job? = null

    private val _loading = MutableStateFlow(0f)
    override val loading: StateFlow<Float> = _loading.asStateFlow()
    private var wantedInstrument: InstrumentId? = null
    private var wantedLayer: InstrumentId? = null
    private var loads = 0
    private val drums = scope.async(Dispatchers.IO) {
        NativePiano.loadDrums(context.assets, "instruments/drums.sf3")
    }

    private val listeners = CopyOnWriteArrayList<PlayerListener>()
    private val midi = MidiInput(context, scope, ::onMidi, ::onMidiPedal)
    override val midiDevices: StateFlow<List<String>> = midi.devices

    @Volatile
    private var transpose = 0

    /** What each held key actually sounds, so that it is released correctly after a transpose. */
    private val soundingAs = IntArray(128)
    private val midiSoundingAs = IntArray(128)

    private var sound = SoundSettings()
    private var tuning = 440

    @Volatile
    override var outputLatencyNanos: Long = DEFAULT_LATENCY
        private set

    override fun resume() {
        resumed = true
        midi.start()
        if (focus.acquire()) openStream() else _state.value = AudioState.Interrupted
    }

    override fun pause() {
        resumed = false
        midi.stop()
        focus.release()
        closeStream(AudioState.Stopped)
    }

    private fun openStream() {
        if (streamJob?.isActive == true) return
        _state.value = AudioState.Starting
        streamJob = scope.launch {
            withContext(control) { applyDeviceDefaults() }
            drums.await()
            while (isActive) {
                // tune() also reopens a stream that was lost to a device change.
                val running = withContext(control) {
                    if (_state.value == AudioState.Running) {
                        NativePiano.tune()
                        isStreamOpen()
                    } else {
                        NativePiano.start()
                    }
                }
                _state.value = if (running) AudioState.Running else AudioState.Unavailable
                delay(TUNE_INTERVAL_MS)
            }
        }
    }

    private fun closeStream(next: AudioState) {
        streamJob?.cancel()
        streamJob = null
        _state.value = next
        allNotesOff()
        scope.launch(control) {
            delay(FADE_OUT_MS) // let the notes fade instead of cutting them off
            if (_state.value == next) NativePiano.stop()
        }
    }

    private fun isStreamOpen(): Boolean {
        val values = DoubleArray(NativePiano.REPORT_SIZE)
        NativePiano.report(values)
        // Trust only plausible readings: some devices report nonsense right after a start.
        if (values[9] in 1.0..400.0) outputLatencyNanos = (values[9] * 1e6).toLong()
        return values[0] > 0.5
    }

    private fun applyDeviceDefaults() {
        val manager = context.getSystemService(AudioManager::class.java)
        NativePiano.setDeviceDefaults(
            sampleRate = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
                ?.toIntOrNull() ?: 0,
            framesPerBurst = manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
                ?.toIntOrNull() ?: 0,
        )
    }

    private fun post(
        type: Int,
        note: Int = 0,
        value: Float = 0f,
        channel: Int = NativePiano.PLAYER,
        timeNanos: Long = 0,
        dueNanos: Long = 0,
    ) = NativePiano.post(type, note, value, channel, timeNanos, dueNanos)

    override fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long) {
        // Touching a key is a request to play, so take back a focus that was lost for good.
        if (resumed && !focus.held) resume()
        if (_state.value == AudioState.Running) {
            val pitch = (note + transpose).coerceIn(PianoRange.FIRST, PianoRange.LAST)
            soundingAs[note] = pitch
            post(NativePiano.NOTE_ON, pitch, velocity, timeNanos = eventTimeNanos)
        }
        val time = if (eventTimeNanos > 0) eventTimeNanos else System.nanoTime()
        for (listener in listeners) listener.onNoteOn(note, velocity, time)
    }

    override fun noteOff(note: Int) {
        if (_state.value == AudioState.Running) post(NativePiano.NOTE_OFF, soundingAs[note])
        val time = System.nanoTime()
        for (listener in listeners) listener.onNoteOff(note, time)
    }

    // A pedal is down while it is held on the screen or by a foot on a real one.
    private val screenPedals = BooleanArray(Pedal.entries.size)
    private val midiPedals = BooleanArray(Pedal.entries.size)
    private val midiLock = Any()

    private fun typeOf(pedal: Pedal) = when (pedal) {
        Pedal.Sustain -> NativePiano.SUSTAIN
        Pedal.Sostenuto -> NativePiano.SOSTENUTO
        Pedal.Soft -> NativePiano.SOFT
    }

    private fun onMidiPedal(pedal: Pedal, down: Boolean, timeNanos: Long) {
        val whole = synchronized(midiLock) {
            midiPedals[pedal.ordinal] = down
            val either = down || screenPedals[pedal.ordinal]
            NativePiano.postMidi(typeOf(pedal), 0, if (either) 1f else 0f, timeNanos)
            either
        }
        if (pedal == Pedal.Sustain) scope.launch { for (listener in listeners) listener.onSustain(whole, timeNanos) }
    }

    /**
     * Runs on the thread of a MIDI port: straight into the engine, then to the listeners on main.
     * The engine expects one voice at a time, and a keyboard can have several ports.
     */
    private fun onMidi(note: Int, velocity: Float, timeNanos: Long) {
        if (note !in PianoRange.FIRST..PianoRange.LAST) return
        synchronized(midiLock) {
            if (velocity > 0f) {
                val pitch = (note + transpose).coerceIn(PianoRange.FIRST, PianoRange.LAST)
                midiSoundingAs[note] = pitch
                NativePiano.postMidi(NativePiano.NOTE_ON, pitch, velocity, timeNanos)
            } else {
                NativePiano.postMidi(NativePiano.NOTE_OFF, midiSoundingAs[note], 0f, timeNanos)
            }
        }
        scope.launch {
            for (listener in listeners) {
                if (velocity > 0f) {
                    listener.onNoteOn(note, velocity, timeNanos)
                } else {
                    listener.onNoteOff(note, timeNanos)
                }
            }
        }
    }

    override fun addListener(listener: PlayerListener) {
        listeners += listener
    }

    override fun removeListener(listener: PlayerListener) {
        listeners -= listener
    }

    override fun setPedal(pedal: Pedal, down: Boolean) {
        val either = synchronized(midiLock) {
            screenPedals[pedal.ordinal] = down
            down || midiPedals[pedal.ordinal]
        }
        post(typeOf(pedal), value = if (either) 1f else 0f)
    }

    override fun allNotesOff() = post(NativePiano.ALL_NOTES_OFF)

    override fun setTuning(a4Hz: Int) {
        tuning = a4Hz
        post(NativePiano.TUNING, value = a4Hz.toFloat())
    }

    override fun setTranspose(semitones: Int) {
        transpose = semitones.coerceIn(-12, 12)
    }

    override fun setInstrument(id: InstrumentId) {
        if (wantedInstrument == id) return
        wantedInstrument = id
        load(id, layer = false) { wantedInstrument == id }
    }

    override fun setLayer(id: InstrumentId?) {
        if (wantedLayer == id) return
        wantedLayer = id
        if (id == null) NativePiano.clearLayer() else load(id, layer = true) { wantedLayer == id }
    }

    /** Instruments can be played while they load; [_loading] follows whatever is still missing. */
    private fun load(id: InstrumentId, layer: Boolean, wanted: () -> Boolean) {
        _loading.value = 0f
        loads++
        scope.launch {
            val progress = launch {
                while (isActive) {
                    delay(80)
                    if (wanted()) _loading.value = NativePiano.loadProgress().coerceAtMost(0.99f)
                }
            }
            withContext(Dispatchers.IO) {
                NativePiano.loadAsset(context.assets, "instruments/${id.file}.sf3", id.gain, layer)
            }
            progress.cancel()
            if (--loads == 0) _loading.value = 1f
        }
    }

    override suspend fun loadSoundFont(file: File): String? {
        val previous = wantedInstrument
        wantedInstrument = null
        _loading.value = 0f
        val error = withContext(Dispatchers.IO) { NativePiano.loadFile(file.path, IMPORT_GAIN) }
        if (error != null && previous != null) {
            setInstrument(previous)
        } else {
            _loading.value = 1f
        }
        return error
    }

    private fun soundEvents(s: SoundSettings): List<Triple<Int, Int, Float>> = listOf(
        Triple(NativePiano.REVERB_SPACE, s.space.ordinal, 0f),
        Triple(NativePiano.REVERB_AMOUNT, 0, s.reverb),
        Triple(NativePiano.CHORUS_AMOUNT, 0, s.chorus),
        Triple(NativePiano.ECHO_AMOUNT, 0, s.echo),
        Triple(NativePiano.ECHO_TIME, 0, s.echoSeconds),
        Triple(NativePiano.EQ_BAND, 0, s.bass),
        Triple(NativePiano.EQ_BAND, 1, s.mid),
        Triple(NativePiano.EQ_BAND, 2, s.treble),
        Triple(NativePiano.SUSTAIN_LEVEL, 0, s.sustain),
        Triple(NativePiano.RESONANCE_AMOUNT, 0, s.resonance),
        Triple(NativePiano.WARMTH, 0, s.warmth),
        Triple(NativePiano.TREMOLO, 0, s.tremolo),
        Triple(NativePiano.TREMOLO_RATE, 0, s.tremoloRate),
        Triple(NativePiano.SHIMMER, 0, s.shimmer),
        Triple(NativePiano.LAYER_LEVEL, 0, s.layerLevel),
    )

    override fun setSound(settings: SoundSettings) {
        val before = soundEvents(sound)
        val first = !soundSent
        soundSent = true
        sound = settings
        // Only what changed: re-selecting the same space would cut off its reverberation.
        soundEvents(settings).forEachIndexed { i, event ->
            if (first || event != before[i]) post(event.first, event.second, event.third)
        }
    }

    private var soundSent = false

    override fun setMetronome(bpm: Int, beatsPerBar: Int) =
        post(NativePiano.METRONOME, beatsPerBar, bpm.toFloat())

    override fun metronomeBeat(): Int = NativePiano.metronomeBeat()

    override fun setGroove(groove: Groove, level: Float) {
        post(NativePiano.GROOVE, groove.ordinal)
        post(NativePiano.DRUM_LEVEL, value = level)
    }

    override fun barNanos(): Long = NativePiano.barNanos()

    override fun loudness(): Float = NativePiano.loudness()

    override fun scheduleNoteOn(note: Int, velocity: Float, dueNanos: Long) {
        if (_state.value != AudioState.Running) return
        post(NativePiano.NOTE_ON, note, velocity, NativePiano.SONG, dueNanos = dueNanos)
    }

    override fun scheduleNoteOff(note: Int, dueNanos: Long) {
        if (_state.value != AudioState.Running) return
        post(NativePiano.NOTE_OFF, note, 0f, NativePiano.SONG, dueNanos = dueNanos)
    }

    override fun schedulePedal(down: Boolean, dueNanos: Long) {
        if (_state.value != AudioState.Running) return
        val value = if (down) 1f else 0f
        post(NativePiano.SUSTAIN, 0, value, NativePiano.SONG, dueNanos = dueNanos)
    }

    override fun stopSong() = post(NativePiano.STOP_CHANNEL, channel = NativePiano.SONG)

    override suspend fun renderWav(song: Song, file: File): Boolean {
        class Event(val type: Int, val note: Int, val value: Float, val time: Long, val order: Int)

        val settings = soundEvents(sound) + Triple(NativePiano.TUNING, 0, tuning.toFloat())
        val events = song.notes.flatMap {
            listOf(
                Event(NativePiano.NOTE_ON, it.note, it.velocity, it.start * 1000, 2),
                Event(NativePiano.NOTE_OFF, it.note, 0f, it.end * 1000, 1),
            )
        } + song.pedal.map {
            Event(NativePiano.SUSTAIN, 0, if (it.down) 1f else 0f, it.time * 1000, 0)
        }
        val sorted = events.sortedWith(compareBy({ it.time }, { it.order }))
        return withContext(Dispatchers.IO) {
            // Rendering is heavy; stay out of the way of the screen and the live sound.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try {
                NativePiano.renderWav(
                    file.path,
                    IntArray(settings.size) { settings[it].first },
                    IntArray(settings.size) { settings[it].second },
                    FloatArray(settings.size) { settings[it].third },
                    LongArray(settings.size),
                    IntArray(sorted.size) { sorted[it].type },
                    IntArray(sorted.size) { sorted[it].note },
                    FloatArray(sorted.size) { sorted[it].value },
                    LongArray(sorted.size) { sorted[it].time },
                )
            } finally {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            }
        }
    }

    override fun resetMeasurements() = NativePiano.resetStats()

    override suspend fun report(): AudioReport = withContext(control) {
        val v = DoubleArray(NativePiano.REPORT_SIZE)
        NativePiano.report(v)
        AudioReport(
            running = v[0] > 0.5,
            exclusive = v[1] > 0.5,
            lowLatency = v[2] > 0.5,
            aaudio = v[3] > 0.5,
            sampleRate = v[4].toInt(),
            framesPerBurst = v[5].toInt(),
            bufferFrames = v[6].toInt(),
            underruns = v[7].toInt(),
            restarts = v[8].toInt(),
            outputLatencyMs = v[9].takeIf { it >= 0.0 },
            peakLoad = v[10],
            activeVoices = v[11].toInt(),
            droppedEvents = v[12].toLong(),
            measuredNotes = v[13].toLong(),
            averageInputDelayMs = v[14],
            maxInputDelayMs = v[15],
        )
    }

    private companion object {
        const val TUNE_INTERVAL_MS = 500L
        const val FADE_OUT_MS = 40L
        const val DUCKED_GAIN = 0.25f
        const val IMPORT_GAIN = 0.8f
        const val DEFAULT_LATENCY = 30_000_000L
    }
}
