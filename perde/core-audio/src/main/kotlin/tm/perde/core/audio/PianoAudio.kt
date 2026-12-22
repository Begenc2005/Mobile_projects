package tm.perde.core.audio

import java.io.File
import kotlinx.coroutines.flow.StateFlow
import tm.perde.core.midi.NoteSink
import tm.perde.core.midi.Song

enum class AudioState {
    /** The stream is being opened. */
    Starting,
    Running,

    /** Another app or a phone call has the audio focus. */
    Interrupted,

    /** The device refused to open an output stream; opening is retried automatically. */
    Unavailable,
    Stopped,
}

/** The instruments that ship with the app. Gains even out how loud the recordings are. */
enum class InstrumentId(val file: String, val gain: Float) {
    ConcertGrand("concert_grand", 1.8f),
    GoldenGrand("golden_grand", 1.8f),
    VelvetGrand("velvet_grand", 1.8f),
    Upright("upright", 1.85f),
    Felt("felt", 1.9f),
    Saloon("saloon", 1.75f),
    ElectricPiano("electric_piano", 0.8f),
    Harpsichord("harpsichord", 1.3f),
    JazzOrgan("jazz_organ", 0.75f),
    ChurchOrgan("church_organ", 0.65f),
    Strings("strings", 0.5f),
    Choir("choir", 0.95f),
    WarmPad("warm_pad", 0.65f),
    MusicBox("music_box", 0.95f),
    Vibraphone("vibraphone", 1f),
}

enum class ReverbSpace { Room, Hall, Cathedral, Plate }

/** Effects. Amounts are 0..1, equalizer bands are decibels. */
data class SoundSettings(
    val space: ReverbSpace = ReverbSpace.Hall,
    val reverb: Float = 0.3f,
    val chorus: Float = 0f,
    val echo: Float = 0f,
    val echoSeconds: Float = 0.38f,
    /** How long the sustain pedal lets notes ring: 0 = not at all, 1 = until the strings stop. */
    val sustain: Float = 0.7f,
    /** How much the open strings answer while the pedal is down. */
    val resonance: Float = 0.6f,
    val bass: Float = 0f,
    val mid: Float = 0f,
    val treble: Float = 0f,
)

/**
 * What keeps the time: a click or a drummer. The order is that of the patterns in drums.cpp.
 * [beatLength] is in quarter notes; the beats of 6/8 and 9/8 are eighths. [beats] of the click is
 * up to the player.
 */
enum class Groove(val beats: Int = 4, val beatLength: Float = 1f) {
    Click,
    Pop,
    Rock,
    Ballad,
    Disco,
    HipHop,
    Funk,
    Shuffle,
    Swing,
    Bossa,
    Reggae,
    Waltz(3),
    SixEight(6, 0.5f),
    Maqsum,
    NineEight(9, 0.5f);

    /** Length of a bar at [bpm] quarter notes a minute. */
    fun barNanos(bpm: Int, clickBeats: Int): Long =
        ((if (this == Click) clickBeats else beats) * beatLength * 60e9 / bpm).toLong()
}

enum class Pedal { Sustain, Sostenuto, Soft }

/** Hears everything the player plays, by touch or on a MIDI keyboard. Always on the main thread. */
interface PlayerListener {
    fun onNoteOn(note: Int, velocity: Float, timeNanos: Long)
    fun onNoteOff(note: Int, timeNanos: Long)
}

/** The instrument as the rest of the app sees it. Call from the main thread. */
interface PianoAudio : NoteSink {
    val state: StateFlow<AudioState>

    /** How much of the current instrument is loaded, 0..1. It can be played all the while. */
    val loading: StateFlow<Float>

    /** Names of connected MIDI keyboards. */
    val midiDevices: StateFlow<List<String>>

    /** The app became visible: take audio focus and open the stream. */
    fun resume()

    /** The app went to the background: release the stream and the focus. */
    fun pause()

    fun addListener(listener: PlayerListener)
    fun removeListener(listener: PlayerListener)

    fun setPedal(pedal: Pedal, down: Boolean)
    fun allNotesOff()
    fun setTuning(a4Hz: Int)

    /** Shifts what the player plays by semitones, -12..12. Listeners hear the keys themselves. */
    fun setTranspose(semitones: Int)
    fun setInstrument(id: InstrumentId)

    /** Loads an SF2 file. Returns null on success, otherwise a technical reason. */
    suspend fun loadSoundFont(file: File): String?
    fun setSound(settings: SoundSettings)

    /** [bpm] 0 turns the metronome off. */
    fun setMetronome(bpm: Int, beatsPerBar: Int)

    /** Beat of the bar that sounded last, from 0; -1 while the metronome is off. */
    fun metronomeBeat(): Int

    /** A new groove starts with the next bar. [level] 0..1 is the loudness of click and drums. */
    fun setGroove(groove: Groove, level: Float)

    /** When the last bar of the metronome or the drums began (System.nanoTime()); 0 without one. */
    fun barNanos(): Long

    /** Current loudness of the output, 0..1, for visuals. */
    fun loudness(): Float

    /** Time between handing a note to the engine and hearing it. */
    val outputLatencyNanos: Long

    // Song playback. Notes sound on the exact sample at [dueNanos] (System.nanoTime()).
    fun scheduleNoteOn(note: Int, velocity: Float, dueNanos: Long)
    fun scheduleNoteOff(note: Int, dueNanos: Long)
    fun schedulePedal(down: Boolean, dueNanos: Long)
    fun stopSong()

    /** Renders a song with the current instrument and effects, faster than real time. */
    suspend fun renderWav(song: Song, file: File): Boolean

    suspend fun report(): AudioReport
    fun resetMeasurements()
}

data class AudioReport(
    val running: Boolean,
    val exclusive: Boolean,
    val lowLatency: Boolean,
    val aaudio: Boolean,
    val sampleRate: Int,
    val framesPerBurst: Int,
    val bufferFrames: Int,
    val underruns: Int,
    val restarts: Int,
    /** From the engine to the converter, as reported by the device; null until known. */
    val outputLatencyMs: Double?,
    /** Worst share of the callback deadline spent rendering, 0..1. */
    val peakLoad: Double,
    val activeVoices: Int,
    val droppedEvents: Long,
    val measuredNotes: Long,
    /** From the touch event to the callback that starts the note. */
    val averageInputDelayMs: Double,
    val maxInputDelayMs: Double,
) {
    /** Touch event to converter. Excludes the touch panel's own scan time and the speaker. */
    val totalLatencyMs: Double?
        get() = if (measuredNotes > 0) outputLatencyMs?.plus(averageInputDelayMs) else null
}
