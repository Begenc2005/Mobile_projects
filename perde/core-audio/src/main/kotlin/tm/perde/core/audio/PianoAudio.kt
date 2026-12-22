package tm.perde.core.audio

import kotlinx.coroutines.flow.StateFlow

/** Receives notes as they are played. Kept separate so touch handling can be tested on its own. */
interface NoteSink {
    /** [eventTimeNanos] is the CLOCK_MONOTONIC time of the touch, or 0 if it has none. */
    fun noteOn(note: Int, velocity: Float, eventTimeNanos: Long)
    fun noteOff(note: Int)
}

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

/** The instrument as the rest of the app sees it. Call from the main thread. */
interface PianoAudio : NoteSink {
    val state: StateFlow<AudioState>

    /** The app became visible: take audio focus and open the stream. */
    fun resume()

    /** The app went to the background: release the stream and the focus. */
    fun pause()

    fun setSustain(down: Boolean)
    fun allNotesOff()
    fun setTuning(a4Hz: Int)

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
